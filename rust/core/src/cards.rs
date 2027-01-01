//! What a mod jar says about itself, whoever's it is: `miracle.mod.toml`, Fabric's
//! `fabric.mod.json`, Quilt's `quilt.mod.json`, (Neo)Forge's `mods.toml`, or an old
//! `mcmod.info` (the Java tool's Litany, for `miracle litany` and `miracle hagiography`).

use std::io::Read;
use std::path::{Path, PathBuf};

use indexmap::IndexMap;

use crate::json::{self, Json};
use crate::jstr;
use crate::modcard::{self, MIRROR};
use crate::toml;

pub const FABRIC: &str = "fabric.mod.json";
pub const QUILT: &str = "quilt.mod.json";
pub const NEOFORGE: &str = "META-INF/neoforge.mods.toml";
pub const FORGE: &str = "META-INF/mods.toml";

#[derive(Debug, Clone)]
pub struct Card {
    pub loader: String,
    pub file: String,
    pub id: String,
    pub name: String,
    pub version: String,
    pub description: String,
    pub authors: Vec<String>,
    pub contributors: Vec<String>,
    pub license: Option<String>,
    pub links: IndexMap<String, String>,
    pub icon: Option<String>,
    pub banner: Option<String>,
    pub color: Option<String>,
    pub jar: PathBuf,
    pub problem: Option<String>,
    pub warnings: Vec<String>,
}

/// A jar, opened: its entries' names and a way to read one.
pub struct Jar {
    zip: zip::ZipArchive<std::fs::File>,
}

impl Jar {
    pub fn open(path: &Path) -> Result<Jar, String> {
        let f = std::fs::File::open(path).map_err(|e| crate::error::reason(&e))?;
        let zip = zip::ZipArchive::new(f).map_err(|e| format!("zip END header not found ({e})"))?;
        Ok(Jar { zip })
    }

    pub fn has(&self, name: &str) -> bool {
        self.zip.index_for_name(name).is_some()
    }

    pub fn bytes(&mut self, name: &str) -> Result<Vec<u8>, String> {
        let mut e = self.zip.by_name(name).map_err(|e| e.to_string())?;
        let mut buf = Vec::new();
        e.read_to_end(&mut buf).map_err(|e| e.to_string())?;
        Ok(buf)
    }

    pub fn text(&mut self, name: &str) -> Result<String, String> {
        Ok(String::from_utf8_lossy(&self.bytes(name)?).into_owned())
    }

    /// The first `n` bytes of an entry (fewer if it's shorter).
    pub fn head(&mut self, name: &str, n: usize) -> Option<Vec<u8>> {
        let e = self.zip.by_name(name).ok()?;
        let mut buf = Vec::new();
        e.take(n as u64).read_to_end(&mut buf).ok()?;
        Some(buf)
    }

    pub fn names(&self) -> Vec<String> {
        self.zip.file_names().map(String::from).collect()
    }

    /// A main attribute of META-INF/MANIFEST.MF.
    pub fn manifest_attr(&mut self, key: &str) -> Option<String> {
        let text = self.text("META-INF/MANIFEST.MF").ok()?;
        let mut logical: Vec<String> = Vec::new();
        for line in text.split('\n') {
            let line = line.strip_suffix('\r').unwrap_or(line);
            if line.is_empty() {
                break; // the main section ends at the first blank line
            }
            if let Some(cont) = line.strip_prefix(' ') {
                if let Some(last) = logical.last_mut() {
                    last.push_str(cont);
                }
            } else {
                logical.push(line.to_string());
            }
        }
        logical.iter().find_map(|l| {
            let (k, v) = l.split_once(':')?;
            k.eq_ignore_ascii_case(key).then(|| v.strip_prefix(' ').unwrap_or(v).to_string())
        })
    }
}

fn bare_name(jar: &Path) -> String {
    let f = jar.file_name().map(|f| f.to_string_lossy().into_owned()).unwrap_or_default();
    f.strip_suffix(".jar").map(String::from).unwrap_or(f)
}

fn unknown(jar: &Path, loader: &str, file: &str, problem: String) -> Card {
    let bare = bare_name(jar);
    Card {
        loader: loader.into(),
        file: file.into(),
        id: bare.clone(),
        name: bare,
        version: "?".into(),
        description: String::new(),
        authors: vec![],
        contributors: vec![],
        license: None,
        links: IndexMap::new(),
        icon: None,
        banner: None,
        color: None,
        jar: jar.to_path_buf(),
        problem: Some(problem),
        warnings: vec![],
    }
}

/// What the jar says, from the first of the loaders' files it has; a card with a problem if none.
pub fn read(jar: &Path) -> Card {
    let bare = bare_name(jar);
    let mut jf = match Jar::open(jar) {
        Ok(j) => j,
        Err(e) => return unknown(jar, "?", "-", format!("can't read it: {e}")),
    };
    let r = (|| -> Result<Option<Card>, String> {
        if jf.has(MIRROR) && !jf.has("miracle.mod.toml") && !jf.has(FABRIC) && !jf.has(QUILT) && !jf.has(FORGE) && !jf.has(NEOFORGE) {
            return Ok(Some(mcmod_info(jar, &jf.text(MIRROR)?)));
        }
        if jf.has("miracle.mod.toml") {
            return Ok(Some(miracle(jar, &mut jf)?));
        }
        if jf.has(FABRIC) {
            return Ok(Some(fabric(jar, &jf.text(FABRIC)?)));
        }
        if jf.has(QUILT) {
            return Ok(Some(quilt(jar, &jf.text(QUILT)?)));
        }
        if jf.has(NEOFORGE) {
            let t = jf.text(NEOFORGE)?;
            return Ok(Some(forge(jar, "NeoForge", NEOFORGE, &t, &mut jf)));
        }
        if jf.has(FORGE) {
            let t = jf.text(FORGE)?;
            return Ok(Some(forge(jar, "Forge", FORGE, &t, &mut jf)));
        }
        Ok(None)
    })();
    match r {
        Ok(Some(c)) => c,
        Ok(None) => unknown(jar, "?", "-", format!("says nothing about itself: no file any loader reads ({bare})")),
        Err(e) => unknown(jar, "?", "-", format!("can't read it: {e}")),
    }
}

fn miracle(jar: &Path, jf: &mut Jar) -> Result<Card, String> {
    let file = "miracle.mod.toml";
    let t = match toml::parse(&jf.text(file)?) {
        Ok(t) => t,
        Err(e) => return Ok(unknown(jar, "MiracleLoader", file, format!("broken {file}: {e}"))),
    };
    let mut warnings = Vec::new();
    let name = jar.file_name().unwrap().to_string_lossy().into_owned();
    let c = match modcard::read(&t, Some(&name), &|p: &str| jf.has(p), &mut |w| warnings.push(w)) {
        Ok(c) => c,
        Err(e) => return Ok(unknown(jar, "MiracleLoader", file, e)),
    };
    Ok(Card {
        loader: "MiracleLoader".into(),
        file: file.into(),
        id: c.id,
        name: c.name,
        version: c.version,
        description: c.description,
        authors: c.authors,
        contributors: c.contributors.iter().map(|c| c.to_string()).collect(),
        license: c.license,
        links: c.links,
        icon: c.icon,
        banner: c.banner,
        color: c.color,
        jar: jar.to_path_buf(),
        problem: None,
        warnings,
    })
}

fn or_else(a: Option<String>, b: &str) -> String {
    match a {
        Some(s) if !jstr::is_blank(&s) => s,
        _ => b.to_string(),
    }
}

fn contact_links(contact: Option<&Json>) -> IndexMap<String, String> {
    let mut links = IndexMap::new();
    if let Some(m) = contact.and_then(Json::obj) {
        for (k, v) in m {
            links.insert(if k == "sources" { "source".into() } else { k.clone() }, v.java_string());
        }
    }
    links
}

fn card(loader: &str, file: &str, jar: &Path, id: String, name: String, version: String, description: String) -> Card {
    Card {
        loader: loader.into(),
        file: file.into(),
        id,
        name,
        version,
        description,
        authors: vec![],
        contributors: vec![],
        license: None,
        links: IndexMap::new(),
        icon: None,
        banner: None,
        color: None,
        jar: jar.to_path_buf(),
        problem: None,
        warnings: vec![],
    }
}

fn fabric(jar: &Path, text: &str) -> Card {
    let j = match json::parse(text) {
        Ok(j) => j,
        Err(e) => return unknown(jar, "Fabric", FABRIC, format!("broken {FABRIC}: {e}")),
    };
    let id = or_else(j.str(&["id"]), "?");
    let mut c = card("Fabric", FABRIC, jar, id.clone(), or_else(j.str(&["name"]), &id), or_else(j.str(&["version"]), "?"), or_else(j.str(&["description"]), ""));
    c.authors = people(j.get(&["authors"]));
    c.contributors = people(j.get(&["contributors"]));
    c.license = license(j.get(&["license"]));
    c.links = contact_links(j.get(&["contact"]));
    c.icon = icon(j.get(&["icon"]));
    c
}

fn quilt(jar: &Path, text: &str) -> Card {
    let j = match json::parse(text) {
        Ok(j) => j,
        Err(e) => return unknown(jar, "Quilt", QUILT, format!("broken {QUILT}: {e}")),
    };
    let meta = j.get(&["quilt_loader", "metadata"]).cloned().unwrap_or(Json::Null);
    let mut authors = vec![];
    let mut contributors = vec![];
    if let Some(people) = meta.get(&["contributors"]).and_then(Json::obj) {
        for (who, role) in people {
            let r = role.java_string().to_lowercase();
            if r.contains("owner") || r.contains("author") {
                authors.push(who.clone());
            } else {
                contributors.push(format!("{who} ({})", role.java_string()));
            }
        }
    }
    let id = or_else(j.str(&["quilt_loader", "id"]), "?");
    let mut c = card("Quilt", QUILT, jar, id.clone(), or_else(meta.str(&["name"]), &id), or_else(j.str(&["quilt_loader", "version"]), "?"), or_else(meta.str(&["description"]), ""));
    c.authors = authors;
    c.contributors = contributors;
    c.license = license(meta.get(&["license"]));
    c.links = contact_links(meta.get(&["contact"]));
    c.icon = icon(meta.get(&["icon"]));
    c
}

/// (Neo)Forge's mods.toml: the first [[mods]] entry, and the file's own license and logo; leniently.
fn forge(jar: &Path, loader: &str, file: &str, text: &str, jf: &mut Jar) -> Card {
    let mut top: IndexMap<String, String> = IndexMap::new();
    let mut m: IndexMap<String, String> = IndexMap::new();
    // 0: top, 1: the first [[mods]], 2: nowhere
    let mut into = 0;
    let mut mods = 0;
    let lines: Vec<&str> = split_lines(text);
    let mut i = 0;
    while i < lines.len() {
        let line = jstr::strip(lines[i]);
        if line.starts_with("[[mods]]") {
            mods += 1;
            into = if mods == 1 { 1 } else { 2 };
            i += 1;
            continue;
        }
        if line.starts_with('[') {
            into = 2;
            i += 1;
            continue;
        }
        let eq = line.find('=');
        if into == 2 || line.starts_with('#') || eq.is_none() {
            i += 1;
            continue;
        }
        let eq = eq.unwrap();
        let key = jstr::strip(&line[..eq]).replace('"', "");
        let mut value = jstr::strip(&line[eq + 1..]).to_string();
        for q in ["'''", "\"\"\""] {
            if value.starts_with(q) {
                let mut sb = value[3..].to_string();
                while !sb.contains(q) && i + 1 < lines.len() {
                    i += 1;
                    sb.push('\n');
                    sb.push_str(lines[i]);
                }
                let body = match sb.find(q) {
                    Some(end) => sb[..end].to_string(),
                    None => sb,
                };
                value = format!("{q}{body}{q}");
                break;
            }
        }
        let v = unquote(&value);
        if into == 0 {
            top.insert(key, v);
        } else {
            m.insert(key, v);
        }
        i += 1;
    }
    let mut version = or_else(m.get("version").cloned(), "?");
    if version.contains("${") {
        if let Some(impl_) = jf.manifest_attr("Implementation-Version") {
            version = impl_;
        }
    }
    let id = or_else(m.get("modId").cloned(), "?");
    let mut links = IndexMap::new();
    if let Some(u) = m.get("displayURL") {
        links.insert("homepage".into(), u.clone());
    }
    if let Some(u) = top.get("issueTrackerURL") {
        links.insert("issues".into(), u.clone());
    }
    let authors = match m.get("authors") {
        None => vec![],
        Some(a) => split_commas(a),
    };
    let credits = m.get("credits").map(|c| vec![c.clone()]).unwrap_or_default();
    let logo = match m.get("logoFile") {
        Some(l) if !jstr::is_blank(l) => Some(l.clone()),
        _ => top.get("logoFile").cloned(),
    };
    let mut c = card(loader, file, jar, id.clone(), or_else(m.get("displayName").cloned(), &id), version, jstr::strip(&or_else(m.get("description").cloned(), "")).to_string());
    c.authors = authors;
    c.contributors = credits;
    c.license = top.get("license").cloned();
    c.links = links;
    c.icon = logo;
    c
}

/// `text.split("\r?\n", -1)`
fn split_lines(text: &str) -> Vec<&str> {
    text.split('\n').map(|l| l.strip_suffix('\r').unwrap_or(l)).collect()
}

/// `s.split("\\s*,\\s*")`, trailing empties dropped as Java does.
fn split_commas(s: &str) -> Vec<String> {
    if !s.contains(',') {
        return vec![s.to_string()];
    }
    let mut parts: Vec<String> = s.split(',').map(|p| p.trim_matches([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']).to_string()).collect();
    // the leading part keeps its leading blanks, the trailing part its trailing ones (\s* only around commas)
    if let (Some(first), Some(orig)) = (parts.first_mut(), s.split(',').next()) {
        *first = orig.trim_end_matches([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']).to_string();
    }
    let n = parts.len();
    if n > 1 {
        if let Some(orig) = s.split(',').last() {
            parts[n - 1] = orig.trim_start_matches([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']).to_string();
        }
    }
    while parts.len() > 1 && parts.last().is_some_and(|p| p.is_empty()) {
        parts.pop();
    }
    parts
}

/// An old Forge mod's mcmod.info (either form), as Prism Launcher reads it: the first entry.
fn mcmod_info(jar: &Path, text: &str) -> Card {
    let j = match json::parse(text) {
        Ok(j) => j,
        Err(e) => return unknown(jar, "Forge (old)", MIRROR, format!("broken {MIRROR}: {e}")),
    };
    let list = match &j {
        Json::Arr(_) => Some(j.clone()),
        _ => j.get(&["modList"]).or_else(|| j.get(&["modlist"])).cloned(),
    };
    let first = list.as_ref().and_then(|l| l.arr().first()).cloned().unwrap_or(Json::Null);
    let id = or_else(first.str(&["modid"]), "?");
    let id = id.strip_prefix("mod_").map(String::from).unwrap_or(id);
    let mut links = IndexMap::new();
    if let Some(u) = first.str(&["url"]).filter(|u| !jstr::is_blank(u)) {
        links.insert("homepage".into(), u);
    }
    let mut authors = people(first.get(&["authorList"]));
    if authors.is_empty() {
        authors = people(first.get(&["authors"]));
    }
    let credits = first.str(&["credits"]);
    let mut c = card("Forge (old)", MIRROR, jar, id.clone(), or_else(first.str(&["name"]), &id), or_else(first.str(&["version"]), "?"), or_else(first.str(&["description"]), ""));
    c.authors = authors;
    c.contributors = match credits {
        Some(cr) if !jstr::is_blank(&cr) => vec![cr],
        _ => vec![],
    };
    c.links = links;
    c.icon = first.str(&["logoFile"]);
    c
}

fn unquote(v: &str) -> String {
    if (v.starts_with("'''") || v.starts_with("\"\"\"")) && v.len() >= 6 {
        return v[3..v.len() - 3].to_string();
    }
    if let Some(rest) = v.strip_prefix('"') {
        // the first quote that isn't escaped
        let b = v.as_bytes();
        let mut end = v[1..].find('"').map(|i| i + 1);
        while let Some(e) = end {
            if b[e - 1] == b'\\' {
                end = v[e + 1..].find('"').map(|i| i + e + 1);
            } else {
                break;
            }
        }
        let inner = match end {
            Some(e) => &v[1..e],
            None => rest,
        };
        return inner.replace("\\\"", "\"").replace("\\n", "\n");
    }
    if let Some(rest) = v.strip_prefix('\'') {
        return match rest.find('\'') {
            Some(e) => rest[..e].to_string(),
            None => rest.to_string(),
        };
    }
    let cut = match v.find('#') {
        Some(h) => &v[..h],
        None => v,
    };
    jstr::strip(cut).to_string()
}

/// Fabric's people: names, or objects with a name.
fn people(o: Option<&Json>) -> Vec<String> {
    let mut out = vec![];
    match o {
        Some(Json::Arr(l)) => {
            for x in l {
                let n = match x {
                    Json::Obj(m) => m.get("name").map(|n| n.java_string()).unwrap_or_else(|| "null".into()),
                    other => other.java_string(),
                };
                if !jstr::is_blank(&n) && n != "null" {
                    out.push(n);
                }
            }
        }
        Some(Json::Str(s)) if !jstr::is_blank(s) => out.push(s.clone()),
        _ => {}
    }
    out
}

fn license(o: Option<&Json>) -> Option<String> {
    match o {
        Some(Json::Arr(l)) => (!l.is_empty()).then(|| l.iter().map(|x| x.java_string()).collect::<Vec<_>>().join(", ")),
        Some(x) => Some(x.java_string()),
        None => None,
    }
}

/// One icon path, or the largest of a size table.
fn icon(o: Option<&Json>) -> Option<String> {
    match o {
        Some(Json::Obj(m)) => {
            let mut best = None;
            let mut best_size: i64 = -1;
            for (k, v) in m {
                if let Ok(s) = k.parse::<i32>() {
                    if s as i64 > best_size {
                        best_size = s as i64;
                        best = Some(v.java_string());
                    }
                }
            }
            best
        }
        Some(x) => Some(x.java_string().trim_start_matches('/').to_string()),
        None => None,
    }
}

/// "  (128x128)" from a PNG's header, "  (missing from the jar!)", "  (not a PNG)", or nothing.
pub fn size(jar: &Path, path: &str) -> String {
    let Ok(mut jf) = Jar::open(jar) else { return String::new() };
    if !jf.has(path) {
        return "  (missing from the jar!)".into();
    }
    let Some(h) = jf.head(path, 24) else { return String::new() };
    if h.len() == 24 && h[0] == 0x89 && &h[1..4] == b"PNG" {
        let w = u32::from_be_bytes([h[16], h[17], h[18], h[19]]) as i32;
        let hh = u32::from_be_bytes([h[20], h[21], h[22], h[23]]) as i32;
        return format!("  ({w}x{hh})");
    }
    "  (not a PNG)".into()
}

/// The jars in a folder, sorted.
pub fn jars(folder: &Path) -> Vec<PathBuf> {
    let Ok(rd) = std::fs::read_dir(folder) else { return vec![] };
    let mut v: Vec<PathBuf> = rd
        .filter_map(|e| e.ok().map(|e| e.path()))
        .filter(|p| p.file_name().is_some_and(|f| f.to_string_lossy().ends_with(".jar")) && p.is_file())
        .collect();
    v.sort();
    v
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn forge_values() {
        assert_eq!(unquote("\"a \\\"b\\\" c\" # x"), "a \"b\" c");
        assert_eq!(unquote("'lit' # x"), "lit");
        assert_eq!(unquote("bare # comment"), "bare");
        assert_eq!(unquote("'''multi\nline'''"), "multi\nline");
        assert_eq!(split_commas("Ann Scribe, Bo"), ["Ann Scribe", "Bo"]);
        assert_eq!(split_commas("solo"), ["solo"]);
    }
}
