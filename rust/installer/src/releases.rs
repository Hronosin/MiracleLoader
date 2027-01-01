//! Other versions of MiracleLoader than the one inside this program: the GitHub releases, each
//! file checked against the `SHA256SUMS` published with it (the first release that has one is
//! 1.52.1, so nothing older is offered). And what is installed where, to update it.
//!
//! The network is used only when asked (the list of releases, a version picked): installing the
//! version inside works offline, as it always did.

use crate::detect::{Env, Kind, Launcher, Os};
use crate::error::{fs, Error, Result};
use crate::payload::{Extras, Payload, MOD_FILES};
use crate::{java, mmc, msg, official, versions, Event};
use std::collections::HashMap;
use std::path::{Path, PathBuf};

pub const REPO: &str = "Hronosin/MiracleLoader";
/// The oldest release with a `SHA256SUMS`.
pub const FIRST_CHECKED: &str = "1.52.1";

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Release {
    /// `1.53.1`, the tag without its `v`.
    pub version: String,
    /// (file name, download link).
    pub assets: Vec<(String, String)>,
}

impl Release {
    fn link(&self, name: &str) -> Option<&str> {
        self.assets.iter().find(|(n, _)| n == name).map(|(_, l)| l.as_str())
    }
}

/// The API's list: published releases from [`FIRST_CHECKED`] on, with their `SHA256SUMS`, newest first.
pub fn parse(json: &str) -> Vec<Release> {
    let Ok(v) = crate::json::parse(json) else { return Vec::new() };
    let mut out: Vec<Release> = v
        .as_array()
        .map(|a| a.as_slice())
        .unwrap_or_default()
        .iter()
        .filter(|r| !r.get("draft").and_then(|d| d.as_bool()).unwrap_or(false))
        .filter(|r| !r.get("prerelease").and_then(|d| d.as_bool()).unwrap_or(false))
        .filter_map(|r| {
            let version = r.get("tag_name")?.as_str()?.trim_start_matches('v').to_string();
            let assets = r
                .get("assets")?
                .as_array()?
                .iter()
                .filter_map(|a| Some((a.get("name")?.as_str()?.to_string(), a.get("browser_download_url")?.as_str()?.to_string())))
                .collect();
            Some(Release { version, assets })
        })
        .filter(|r| versions::compare(&r.version, FIRST_CHECKED).is_ge() && r.link("SHA256SUMS").is_some())
        .collect();
    out.sort_by(|a, b| versions::compare(&b.version, &a.version));
    out
}

/// The releases, from GitHub's API.
pub fn list() -> Result<Vec<Release>> {
    let url = format!("https://api.github.com/repos/{REPO}/releases?per_page=30");
    let body = java::get(&url, "api.github.com", &mut |_, _| {})?;
    Ok(parse(&String::from_utf8_lossy(&body)))
}

/// `SHA256SUMS`: file name to hash (`hash  name`, or `hash *name`).
pub fn parse_sums(text: &str) -> HashMap<String, String> {
    text.lines()
        .filter_map(|l| {
            let (hash, name) = l.trim().split_once(char::is_whitespace)?;
            let name = name.trim_start().trim_start_matches('*');
            (hash.len() == 64 && hash.bytes().all(|b| b.is_ascii_hexdigit())).then(|| (name.to_string(), hash.to_ascii_lowercase()))
        })
        .collect()
}

/// The release's file for each of the payload's: (the name in a payload folder, the release's file).
/// The loader is required; the libraries are taken when the release has them.
pub fn files_of(release: &Release) -> Vec<(&'static str, String)> {
    let v = &release.version;
    let pick = |prefix: &str, not: &str| {
        release.assets.iter().map(|(n, _)| n).find(|n| n.starts_with(prefix) && n.ends_with(".jar") && (not.is_empty() || !n.starts_with(not))).cloned()
    };
    let mut out = vec![("miracle-loader.jar", format!("miracle-loader-{v}.jar"))];
    for (file, found) in [
        ("miracle-toolchain.jar", pick(&format!("miracle-toolchain-{v}"), "")),
        ("event-horizon.jar", pick("event-horizon-", "event-horizon-experimental")),
        ("opwgb.jar", pick("opwgb-", "")),
        ("miracle-embroidery.jar", pick("miracle-embroidery-", "")),
    ] {
        if let Some(f) = found {
            out.push((file, f));
        }
    }
    out
}

/// Where downloaded releases are kept: the system's cache folder, `MiracleHub/releases/<version>`.
pub fn cache_dir(env: &Env) -> PathBuf {
    let base = match env.os {
        Os::Windows => env.local_appdata.clone().unwrap_or_else(|| env.home.join("AppData/Local")),
        Os::Mac => env.home.join("Library/Caches"),
        Os::Linux => std::env::var_os("XDG_CACHE_HOME").map(PathBuf::from).unwrap_or_else(|| env.home.join(".cache")),
    };
    base.join("MiracleHub").join("releases")
}

/// The release's loader and libraries, each checked against its `SHA256SUMS`: from the cache when
/// a file there still has the hash, else downloaded. Refused whole when any file doesn't match.
pub fn payload(release: &Release, cache: &Path, events: &mut dyn FnMut(Event)) -> Result<Payload> {
    let v = &release.version;
    let dir = cache.join(v);
    fs::create_dir_all(&dir)?;
    let sums_link = release.link("SHA256SUMS").ok_or_else(|| Error(msg!("e.nosums", v)))?;
    events(Event::Step(msg!("s.release", v)));
    let sums = parse_sums(&String::from_utf8_lossy(&java::get(sums_link, "SHA256SUMS", &mut |_, _| {})?));
    for (file, name) in files_of(release) {
        let want = sums.get(&name).ok_or_else(|| Error(msg!("e.notinsums", name, v)))?;
        let at = dir.join(file);
        if std::fs::read(&at).is_ok_and(|b| java::sha256_hex(&b) == *want) {
            continue;
        }
        let link = release.link(&name).ok_or_else(|| Error(msg!("e.noasset", name, v)))?;
        events(Event::Step(msg!("s.java.download", name)));
        let bytes = java::get(link, &name, &mut |d, t| events(Event::Progress(d, t)))?;
        check(&bytes, want, &name)?;
        fs::write(&at, &bytes)?;
    }
    Payload::from_dir(&dir, v)
}

/// The bytes' SHA-256 against the published one.
pub fn check(bytes: &[u8], want: &str, name: &str) -> Result<()> {
    let got = java::sha256_hex(bytes);
    if got != want.to_ascii_lowercase() {
        return Err(Error(msg!("e.checksum", name, want, got)));
    }
    Ok(())
}

// --- what's installed, to update ----------------------------------------------------------------

/// Where MiracleLoader is, in one launcher.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Installed {
    /// What to show: the instance's name, or the profile's.
    pub name: String,
    pub target: crate::Target,
    pub minecraft: String,
    pub version: String,
    /// The libraries it has (for an update to bring the same).
    pub extras: Extras,
}

/// The libraries in a mods folder, by the installer's file names.
pub fn extras_in(mods: &Path) -> Extras {
    let has = |f: &str| mods.join(f).is_file();
    Extras { toolchain: has(MOD_FILES[0]), horizon: has(MOD_FILES[1]), fabric: has(MOD_FILES[2]) || has(MOD_FILES[3]) }
}

pub fn installed(l: &Launcher) -> Vec<Installed> {
    if l.kind == Kind::Official {
        return official::installed(&l.root)
            .into_iter()
            .map(|(mc, version)| Installed {
                name: official::profile_name(&mc),
                target: crate::Target::Version(mc.clone()),
                extras: extras_in(&official::game_dir(&l.root, &mc).join("mods")),
                minecraft: mc,
                version,
            })
            .collect();
    }
    mmc::instances(&l.root)
        .into_iter()
        .filter_map(|i| {
            let version = i.miracle.clone()?;
            Some(Installed {
                name: i.name.clone(),
                extras: extras_in(&mmc::game_dir(&i.dir).join("mods")),
                target: crate::Target::Instance(i.dir),
                minecraft: i.minecraft.unwrap_or_default(),
                version,
            })
        })
        .collect()
}

/// Installs older than `version`.
pub fn outdated(all: &[Installed], version: &str) -> Vec<Installed> {
    all.iter().filter(|i| i.version == "?" || versions::compare(&i.version, version).is_lt()).cloned().collect()
}

/// Brings each to the payload's version, with the libraries it had; Java is left as it is.
pub fn update(l: &Launcher, which: &[Installed], payload: &Payload, events: &mut dyn FnMut(Event)) -> Result<usize> {
    for i in which {
        events(Event::Step(msg!("s.update", i.name, i.version, payload.version)));
        let req = crate::Request { launcher: l.clone(), target: i.target.clone(), extras: i.extras, java: crate::JavaChoice::Leave };
        crate::install(&req, payload, events)?;
    }
    Ok(which.len())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::TempDir;

    const API: &str = r#"[
      {"tag_name":"v1.53.1","draft":false,"prerelease":false,"assets":[
        {"name":"SHA256SUMS","browser_download_url":"https://x/1.53.1/SHA256SUMS"},
        {"name":"miracle-loader-1.53.1.jar","browser_download_url":"https://x/1.53.1/l"},
        {"name":"miracle-toolchain-1.53.1.jar","browser_download_url":"https://x/1.53.1/t"},
        {"name":"miracle-toolchain-1.53.1.zip","browser_download_url":"https://x/1.53.1/tz"},
        {"name":"event-horizon-experimental-1.3.0.jar","browser_download_url":"https://x/1.53.1/ehx"},
        {"name":"event-horizon-1.2.0.jar","browser_download_url":"https://x/1.53.1/eh"},
        {"name":"opwgb-1.16.0.jar","browser_download_url":"https://x/1.53.1/o"}]},
      {"tag_name":"v1.54.0-rc","draft":false,"prerelease":true,"assets":[{"name":"SHA256SUMS","browser_download_url":"u"}]},
      {"tag_name":"v1.52.0","draft":false,"prerelease":false,"assets":[{"name":"SHA256SUMS","browser_download_url":"u"}]},
      {"tag_name":"v1.52.1","draft":false,"prerelease":false,"assets":[{"name":"SHA256SUMS","browser_download_url":"u"}]},
      {"tag_name":"v1.53.0","draft":false,"prerelease":false,"assets":[{"name":"miracle-loader-1.53.0.jar","browser_download_url":"u"}]}
    ]"#;

    #[test]
    fn the_list() {
        let r = parse(API);
        assert_eq!(r.iter().map(|r| r.version.as_str()).collect::<Vec<_>>(), ["1.53.1", "1.52.1"]);
        assert_eq!(
            files_of(&r[0]),
            [
                ("miracle-loader.jar", "miracle-loader-1.53.1.jar".to_string()),
                ("miracle-toolchain.jar", "miracle-toolchain-1.53.1.jar".to_string()),
                ("event-horizon.jar", "event-horizon-1.2.0.jar".to_string()),
                ("opwgb.jar", "opwgb-1.16.0.jar".to_string()),
            ]
        );
        assert!(parse("not json").is_empty());
    }

    #[test]
    fn sums() {
        let h = "a".repeat(64);
        let s = parse_sums(&format!("{h}  miracle-loader-1.53.1.jar\n{h} *opwgb-1.16.0.jar\nnonsense\n"));
        assert_eq!(s.len(), 2);
        assert_eq!(s["opwgb-1.16.0.jar"], h);
        assert!(check(b"x", &java::sha256_hex(b"x"), "x").is_ok());
        assert_eq!(check(b"x", &h, "x").unwrap_err().0.key, "e.checksum");
    }

    #[test]
    fn what_to_update() {
        let t = TempDir::new("releases-installed");
        let root = t.path();
        for (name, v, mods) in
            [("Old", Some("1.52.0"), &["miracle-toolchain.jar", "opwgb.jar"][..]), ("New", Some("1.54.0"), &[][..]), ("Plain", None, &[][..])]
        {
            let dir = root.join("instances").join(name);
            std::fs::create_dir_all(dir.join(".minecraft/mods")).unwrap();
            std::fs::write(dir.join("instance.cfg"), format!("name={name}\n")).unwrap();
            let mut comps = vec![serde_json::json!({"uid": "net.minecraft", "version": "26.4.1"})];
            if let Some(v) = v {
                comps.push(serde_json::json!({"uid": mmc::UID, "cachedVersion": v}));
                std::fs::create_dir_all(dir.join("patches")).unwrap();
                std::fs::write(dir.join("patches").join(format!("{}.json", mmc::UID)), format!(r#"{{"version":"{v}"}}"#)).unwrap();
            }
            std::fs::write(dir.join("mmc-pack.json"), serde_json::json!({"components": comps, "formatVersion": 1}).to_string()).unwrap();
            for m in mods {
                std::fs::write(dir.join(".minecraft/mods").join(m), "x").unwrap();
            }
        }
        let l = Launcher { kind: Kind::Prism, root: root.to_path_buf(), flatpak: false };
        let all = installed(&l);
        assert_eq!(all.iter().map(|i| i.name.as_str()).collect::<Vec<_>>(), ["New", "Old"]);
        let old = outdated(&all, "1.54.0");
        assert_eq!(old.len(), 1);
        assert_eq!(old[0].version, "1.52.0");
        assert_eq!(old[0].extras, Extras { toolchain: true, horizon: false, fabric: true });
        assert!(outdated(&all, "1.52.0").is_empty());
    }

    #[test]
    fn cache_folders() {
        let env = Env {
            os: Os::Windows,
            home: PathBuf::from("C:/Users/x"),
            appdata: None,
            local_appdata: Some(PathBuf::from("C:/Users/x/AppData/Local")),
            xdg_data_home: None,
            program_files: Vec::new(),
        };
        assert_eq!(cache_dir(&env), PathBuf::from("C:/Users/x/AppData/Local/MiracleHub/releases"));
    }
}
