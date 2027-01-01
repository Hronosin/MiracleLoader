//! Everything fetched from Mojang, cached under MIRACLE_HOME (`~/.cache/miracle`), in the same
//! layout as the Java tool, so the two share one cache:
//!
//! ```text
//! minecraft/versions/<v>/<v>.json, client.jar, server/...
//! minecraft/libraries/<maven path>
//! minecraft/assets/indexes, objects
//! dictionaries/<v>/client.jar, mappings.txt, api.jar   (for miracle-bake)
//! ```

use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime};

use crate::env::{self, Os};
use crate::error::{At, Fail, Res};
use crate::http::{self, Job};
use crate::json::{self, Json};

pub const MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

#[derive(Debug, Clone)]
pub struct Version {
    pub id: String,
    pub json: Json,
    pub dir: PathBuf,
}

impl Version {
    pub fn obfuscated(&self) -> bool {
        self.json.get(&["downloads", "client_mappings"]).is_some()
    }

    pub fn java_major(&self) -> i64 {
        match self.json.get(&["javaVersion", "majorVersion"]) {
            Some(Json::Long(n)) => *n,
            Some(Json::Double(d)) => *d as i64,
            _ => 8,
        }
    }
}

pub struct Server {
    pub jar: PathBuf,
    pub libraries: Vec<PathBuf>,
}

pub fn home() -> PathBuf {
    env::miracle_home()
}

pub fn mc() -> PathBuf {
    home().join("minecraft")
}

pub fn dictionaries() -> PathBuf {
    match env::var("MIRACLE_DICTIONARIES") {
        Some(d) => PathBuf::from(d),
        None => home().join("dictionaries"),
    }
}

fn parse_json(text: &str, what: &Path) -> Res<Json> {
    json::parse(text).map_err(|e| Fail::io(format!("{}: {e}", what.display())))
}

pub fn version(id: &str) -> Res<Version> {
    let dir = mc().join("versions").join(id);
    let file = dir.join(format!("{id}.json"));
    if !file.is_file() {
        let manifest = json::parse(&manifest()?).map_err(|e| Fail::io(e.0))?;
        let mut url = None;
        for v in manifest.arr_at(&["versions"]) {
            if v.str(&["id"]).as_deref() == Some(id) {
                url = v.str(&["url"]);
            }
        }
        let Some(url) = url else {
            return Err(Fail::Heresy(format!(
                "Mojang has never heard of Minecraft '{id}'. Latest release: {}",
                manifest.str(&["latest", "release"]).unwrap_or_else(|| "null".into())
            )));
        };
        std::fs::create_dir_all(&dir).at(&dir)?;
        std::fs::write(&file, http::text(&url)?).at(&file)?;
    }
    let text = std::fs::read_to_string(&file).at(&file)?;
    Ok(Version { id: id.to_string(), json: parse_json(&text, &file)?, dir })
}

/// The version list, refreshed at most once an hour (an old one when offline).
pub fn manifest() -> Res<String> {
    let cached = mc().join("version_manifest_v2.json");
    if let Ok(meta) = std::fs::metadata(&cached) {
        if meta.is_file() {
            if let Ok(m) = meta.modified() {
                if SystemTime::now().duration_since(m).unwrap_or_default() < Duration::from_secs(3600) {
                    return std::fs::read_to_string(&cached).at(&cached);
                }
            }
        }
    }
    match http::text(MANIFEST) {
        Ok(text) => {
            let parent = cached.parent().unwrap();
            std::fs::create_dir_all(parent).at(parent)?;
            std::fs::write(&cached, &text).at(&cached)?;
            Ok(text)
        }
        Err(e) => {
            if cached.is_file() {
                std::fs::read_to_string(&cached).at(&cached)
            } else {
                Err(e)
            }
        }
    }
}

pub fn latest_release() -> Res<String> {
    let m = json::parse(&manifest()?).map_err(|e| Fail::io(e.0))?;
    Ok(m.str(&["latest", "release"]).unwrap_or_else(|| "null".into()))
}

pub fn client_jar(v: &Version) -> Res<PathBuf> {
    let jar = v.dir.join("client.jar");
    http::fetch(&Job {
        url: v.json.str(&["downloads", "client", "url"]).unwrap_or_default(),
        dest: jar.clone(),
        sha1: v.json.str(&["downloads", "client", "sha1"]),
    })?;
    Ok(jar)
}

/// Every library this OS needs, natives included.
pub fn libraries(v: &Version) -> Res<Vec<PathBuf>> {
    let mut jobs = Vec::new();
    let mut paths = Vec::new();
    for lib in v.json.arr_at(&["libraries"]) {
        if !rules_allow(lib.get(&["rules"])) {
            continue;
        }
        let Some(artifact) = lib.get(&["downloads", "artifact"]) else { continue };
        if let Some(name) = lib.str(&["name"]) {
            if name.contains(":natives-") && !natives_match_arch(&name) {
                continue;
            }
        }
        let dest = lib_path(&artifact.str(&["path"]).unwrap_or_default());
        jobs.push(Job { url: artifact.str(&["url"]).unwrap_or_default(), dest: dest.clone(), sha1: artifact.str(&["sha1"]) });
        paths.push(dest);
    }
    http::fetch_all(&format!("libraries for {}", v.id), &jobs)?;
    Ok(paths)
}

/// `minecraft/libraries/<maven path>`, the path's slashes as this OS's.
fn lib_path(maven: &str) -> PathBuf {
    let mut p = mc().join("libraries");
    for part in maven.split('/') {
        p.push(part);
    }
    p
}

/// Natives the old way (up to 1.18.2): classifier jars unpacked into `dir`. Returns how many.
pub fn extract_natives(v: &Version, dir: &Path) -> Res<usize> {
    let mut jobs = Vec::new();
    let mut excludes: Vec<Vec<String>> = Vec::new();
    let bits = if env::os_arch().contains("64") { "64" } else { "32" };
    for lib in v.json.arr_at(&["libraries"]) {
        if !rules_allow(lib.get(&["rules"])) {
            continue;
        }
        let Some(classifier) = lib.str(&["natives", Os::current().mojang()]) else { continue };
        let Some(jar) = lib.get(&["downloads", "classifiers", &classifier.replace("${arch}", bits)]) else { continue };
        jobs.push(Job { url: jar.str(&["url"]).unwrap_or_default(), dest: lib_path(&jar.str(&["path"]).unwrap_or_default()), sha1: jar.str(&["sha1"]) });
        let ex: Vec<String> = lib.arr_at(&["extract", "exclude"]).iter().map(|e| e.java_string()).collect();
        excludes.push(if ex.is_empty() { vec!["META-INF/".into()] } else { ex });
    }
    if jobs.is_empty() {
        return Ok(0);
    }
    http::fetch_all(&format!("natives for {}", v.id), &jobs)?;
    std::fs::create_dir_all(dir).at(dir)?;
    for (i, job) in jobs.iter().enumerate() {
        let f = std::fs::File::open(&job.dest).at(&job.dest)?;
        let mut zip = zip::ZipArchive::new(f).map_err(|e| Fail::io(format!("{}: {e}", job.dest.display())))?;
        for n in 0..zip.len() {
            let mut e = zip.by_index(n).map_err(|e| Fail::io(e.to_string()))?;
            let name = e.name().to_string();
            if e.is_dir() || excludes[i].iter().any(|x| name.starts_with(x.as_str())) || name.contains("..") {
                continue;
            }
            if name.starts_with('/') || name.starts_with('\\') || name.contains(':') {
                continue; // "/etc/..." or "C:\\...": not ours to write
            }
            let out = name.split('/').fold(dir.to_path_buf(), |p, s| p.join(s));
            if out.is_file() && std::fs::metadata(&out).map(|m| m.len()).unwrap_or(0) == e.size() {
                continue;
            }
            std::fs::create_dir_all(out.parent().unwrap()).at(&out)?;
            let mut buf = Vec::new();
            e.read_to_end(&mut buf).at(&job.dest)?;
            std::fs::write(&out, buf).at(&out)?;
        }
    }
    Ok(jobs.len())
}

/// Libraries for compiling against: no natives.
pub fn compile_libraries(v: &Version) -> Res<Vec<PathBuf>> {
    Ok(libraries(v)?
        .into_iter()
        .filter(|p| !p.file_name().unwrap().to_string_lossy().contains("-natives-"))
        .collect())
}

/// The asset index and objects; returns the index id.
pub fn assets(v: &Version) -> Res<String> {
    let id = v.json.str(&["assetIndex", "id"]).unwrap_or_default();
    let index = mc().join("assets").join("indexes").join(format!("{id}.json"));
    http::fetch(&Job { url: v.json.str(&["assetIndex", "url"]).unwrap_or_default(), dest: index.clone(), sha1: v.json.str(&["assetIndex", "sha1"]) })?;
    let text = std::fs::read_to_string(&index).at(&index)?;
    let parsed = parse_json(&text, &index)?;
    let mut jobs = Vec::new();
    if let Some(objects) = parsed.get(&["objects"]).and_then(Json::obj) {
        for o in objects.values() {
            let hash = o.str(&["hash"]).unwrap_or_default();
            let sub = format!("{}/{}", &hash[..2.min(hash.len())], hash);
            jobs.push(Job {
                url: format!("https://resources.download.minecraft.net/{sub}"),
                dest: mc().join("assets").join("objects").join(&hash[..2.min(hash.len())]).join(&hash),
                sha1: Some(hash.clone()),
            });
        }
    }
    http::fetch_all(&format!("assets (sounds, languages) for {}", v.id), &jobs)?;
    Ok(id)
}

/// The dedicated server, unpacked from Mojang's bundler: its jar and its libraries.
pub fn server(v: &Version) -> Res<Server> {
    let bundle = v.dir.join("server-bundle.jar");
    let Some(url) = v.json.str(&["downloads", "server", "url"]) else {
        return Err(Fail::io(format!("Minecraft {} has no dedicated server download", v.id)));
    };
    http::fetch(&Job { url, dest: bundle.clone(), sha1: v.json.str(&["downloads", "server", "sha1"]) })?;
    let out = v.dir.join("server");
    let f = std::fs::File::open(&bundle).at(&bundle)?;
    let mut zip = zip::ZipArchive::new(f).map_err(|e| Fail::io(format!("{}: {e}", bundle.display())))?;
    if zip.by_name("META-INF/versions.list").is_err() {
        return Ok(Server { jar: bundle, libraries: vec![] }); // old single-jar server
    }
    let mut server_jar = None;
    let mut libs = Vec::new();
    for list_name in ["META-INF/versions.list", "META-INF/libraries.list"] {
        let mut list = String::new();
        zip.by_name(list_name).map_err(|e| Fail::io(e.to_string()))?.read_to_string(&mut list).at(&bundle)?;
        let versions = list_name.contains("versions");
        let (inner, sub) = if versions { ("META-INF/versions/", "versions") } else { ("META-INF/libraries/", "libraries") };
        for line in list.split('\n') {
            let parts: Vec<&str> = crate::jstr::strip(line).split('\t').collect();
            if parts.len() < 3 {
                continue;
            }
            let dest = parts[2].split('/').fold(out.join(sub), |p, s| p.join(s));
            if !dest.is_file() {
                std::fs::create_dir_all(dest.parent().unwrap()).at(&dest)?;
                let mut buf = Vec::new();
                zip.by_name(&format!("{inner}{}", parts[2])).map_err(|e| Fail::io(e.to_string()))?.read_to_end(&mut buf).at(&bundle)?;
                std::fs::write(&dest, buf).at(&dest)?;
            }
            if versions {
                server_jar = Some(dest);
            } else {
                libs.push(dest);
            }
        }
    }
    Ok(Server { jar: server_jar.unwrap_or(bundle), libraries: libs })
}

/// client.jar, plus mappings.txt for obfuscated versions, where miracle-bake expects them.
pub fn dictionary(v: &Version) -> Res<PathBuf> {
    let d = dictionaries().join(&v.id);
    std::fs::create_dir_all(&d).at(&d)?;
    let client = client_jar(v)?;
    let copy = d.join("client.jar");
    let size = |p: &Path| std::fs::metadata(p).map(|m| m.len()).ok();
    if !copy.is_file() || size(&copy) != size(&client) {
        let _ = std::fs::remove_file(&copy);
        if std::fs::hard_link(&client, &copy).is_err() {
            std::fs::copy(&client, &copy).at(&copy)?;
        }
    }
    if v.obfuscated() {
        http::fetch(&Job {
            url: v.json.str(&["downloads", "client_mappings", "url"]).unwrap_or_default(),
            dest: d.join("mappings.txt"),
            sha1: v.json.str(&["downloads", "client_mappings", "sha1"]),
        })?;
    }
    Ok(d)
}

pub fn arm64() -> bool {
    matches!(env::os_arch(), "aarch64" | "arm64")
}

/// Mojang lists natives for every architecture under the same OS rule; keep ours only.
fn natives_match_arch(name: &str) -> bool {
    let classifier = &name[name.find(":natives-").unwrap() + ":natives-".len()..];
    let is_arm = classifier.ends_with("-arm64") || classifier.ends_with("aarch_64");
    let is_x86 = classifier.ends_with("-x86");
    if arm64() {
        is_arm
    } else {
        !is_arm && !is_x86
    }
}

/// Mojang's rule lists: start disallowed, every matching rule sets allow/disallow; rules that
/// need launcher "features" never match.
pub fn rules_allow(rules: Option<&Json>) -> bool {
    rules_allow_on(rules, Os::current(), env::os_arch())
}

pub fn rules_allow_on(rules: Option<&Json>, os: Os, arch: &str) -> bool {
    let list = rules.map(|r| r.arr()).unwrap_or(&[]);
    if list.is_empty() {
        return true;
    }
    let mut allowed = false;
    for r in list {
        if r.get(&["features"]).is_some() {
            continue;
        }
        let rule_os = r.str(&["os", "name"]);
        let rule_arch = r.str(&["os", "arch"]);
        let matches = rule_os.as_deref().map_or(true, |o| o == os.mojang())
            && rule_arch.as_deref().map_or(true, |a| a != "x86" || arch == "x86");
        if matches {
            allowed = r.str(&["action"]).as_deref() == Some("allow");
        }
    }
    allowed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rules_per_os() {
        let rules = json::parse(r#"[{"action":"allow"},{"action":"disallow","os":{"name":"osx"}}]"#).unwrap();
        assert!(rules_allow_on(Some(&rules), Os::Linux, "amd64"));
        assert!(rules_allow_on(Some(&rules), Os::Windows, "amd64"));
        assert!(!rules_allow_on(Some(&rules), Os::Mac, "aarch64"));
        let only_win = json::parse(r#"[{"action":"allow","os":{"name":"windows"}}]"#).unwrap();
        assert!(rules_allow_on(Some(&only_win), Os::Windows, "amd64"));
        assert!(!rules_allow_on(Some(&only_win), Os::Linux, "amd64"));
        let x86 = json::parse(r#"[{"action":"allow","os":{"arch":"x86"}}]"#).unwrap();
        assert!(!rules_allow_on(Some(&x86), Os::Windows, "amd64"));
        assert!(rules_allow_on(Some(&x86), Os::Windows, "x86"));
        let feature = json::parse(r#"[{"action":"allow","features":{"is_demo_user":true}}]"#).unwrap();
        assert!(!rules_allow_on(Some(&feature), Os::Linux, "amd64"));
        assert!(rules_allow_on(None, Os::Linux, "amd64"));
    }
}
