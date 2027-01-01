//! The mod card (loader/src/.../ModCard.java): what a mod says about itself in
//! `miracle.mod.toml`, read and checked as the loader reads it, and its mirror for launchers,
//! `mcmod.info`, written as the loader's build and `bake` write it.

use std::collections::BTreeMap;
use std::path::Path;

use indexmap::IndexMap;

use crate::jstr;
use crate::toml::{self, Doc, Value};

pub const METADATA_FILE: &str = "miracle.mod.toml";
pub const MIRROR: &str = "mcmod.info";

const ALIASES: [(&str, &str); 3] = [("description", "gospel"), ("contributors", "apostles"), ("links", "relics")];

#[derive(Debug, Clone, PartialEq)]
pub struct Contributor {
    pub name: String,
    pub role: Option<String>,
}

impl std::fmt::Display for Contributor {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match &self.role {
            None => f.write_str(&self.name),
            Some(r) => write!(f, "{} ({})", self.name, r),
        }
    }
}

#[derive(Debug, Clone)]
pub struct ModCard {
    pub id: String,
    pub name: String,
    pub version: String,
    pub authors: Vec<String>,
    pub description: String,
    pub contributors: Vec<Contributor>,
    pub license: Option<String>,
    pub links: IndexMap<String, String>,
    pub icons: BTreeMap<u32, String>,
    pub icon: Option<String>,
    pub banner: Option<String>,
    pub color: Option<String>,
}

/// Reads the card from a parsed `miracle.mod.toml`. `jar` (its file name) starts every message;
/// `in_jar` says whether a path is in the jar. Err is what the loader throws (IllegalArgumentException).
pub fn read(toml: &Doc, jar: Option<&str>, in_jar: &dyn Fn(&str) -> bool, warn: &mut dyn FnMut(String)) -> Result<ModCard, String> {
    let where_ = format!("{}{}", jar.map(|j| format!("{j}: ")).unwrap_or_default(), METADATA_FILE);
    let whose = jar.unwrap_or(METADATA_FILE).to_string();
    for (a, b) in ALIASES {
        if toml.contains_key(a) && toml.contains_key(b) {
            return Err(format!("{where_} has both {a} and {b}: they are one key ({b} is {a}'s other name). Keep one."));
        }
    }
    let id = toml.get("id").and_then(Value::as_str).unwrap_or("").to_string();
    let name = match toml.get("name").and_then(Value::as_str) {
        Some(s) if !jstr::is_blank(s) => s.to_string(),
        _ => id.clone(),
    };
    let version = match toml.get("version").and_then(Value::as_str) {
        Some(s) if !jstr::is_blank(s) => s.to_string(),
        _ => "0.0.0".to_string(),
    };
    let authors: Vec<String> = match toml.get("authors") {
        Some(Value::List(l)) => l.clone(),
        _ => vec![],
    };
    let description = string(toml, &where_, "description", Some("gospel"))?.map(|d| jstr::strip(&d).to_string()).unwrap_or_default();

    let c_key = if toml.contains_key("apostles") { "apostles" } else { "contributors" };
    let mut contributors = Vec::new();
    match toml.get(c_key) {
        None => {}
        Some(Value::List(l)) => {
            for entry in l {
                let (who, role) = match entry.find(':') {
                    None => (jstr::strip(entry).to_string(), None),
                    Some(i) => (jstr::strip(&entry[..i]).to_string(), Some(jstr::strip(&entry[i + 1..]).to_string())),
                };
                if who.is_empty() {
                    return Err(format!("{where_}, {c_key} = [..., \"{entry}\"]: a contributor needs a name"));
                }
                contributors.push(Contributor { name: who, role: role.filter(|r| !r.is_empty()) });
            }
        }
        Some(_) => return Err(format!("{where_}, {c_key}: a list of names, [\"Name\", \"Name: what they did\"]")),
    }

    let license = string(toml, &where_, "license", None)?;

    let mut links = IndexMap::new();
    let l_key = if toml.contains_key("relics") { "relics" } else { "links" };
    match toml.get(l_key) {
        None => {}
        Some(Value::Table(t)) => {
            for (key, url) in t {
                let url = jstr::strip(url).to_string();
                if web(&url) {
                    links.insert(key.clone(), url);
                } else {
                    warn(format!("{where_}, {l_key}.{key} = \"{url}\" isn't an http(s) address. Dropped."));
                }
            }
        }
        Some(_) => return Err(format!("{where_}, {l_key}: an inline table, {{ homepage = \"https://...\" }}")),
    }

    let mut icons = BTreeMap::new();
    let icon = match toml.get("icon") {
        None => None,
        Some(Value::Str(s)) => path(s, &format!("{whose}: icon"), in_jar, warn),
        Some(Value::Table(m)) => {
            for (size, p) in m {
                if !is_size(size) {
                    return Err(format!(
                        "{where_}, icon = {{ {size} = ... }}: sizes are pixels, {{ 16 = \"icon16.png\", 128 = \"icon.png\" }}"
                    ));
                }
                if let Some(p) = path(p, &format!("{whose}: icon.{size}"), in_jar, warn) {
                    icons.insert(size.parse::<u32>().unwrap(), p);
                }
            }
            icons.values().next_back().cloned()
        }
        Some(_) => return Err(format!("{where_}, icon: a path in the jar, or {{ 16 = \"...\", 128 = \"...\" }}")),
    };

    let banner = string(toml, &where_, "banner", None)?.and_then(|b| path(&b, &format!("{whose}: banner"), in_jar, warn));

    let mut color = string(toml, &where_, "color", None)?;
    if let Some(c) = &color {
        let ok = c.len() == 7 && c.starts_with('#') && c[1..].chars().all(|h| h.is_ascii_hexdigit());
        if !ok {
            return Err(format!("{where_}, color = \"{c}\": a colour is \"#rrggbb\", like \"#d4af37\""));
        }
        color = Some(c.to_ascii_lowercase());
    }
    Ok(ModCard { id, name, version, authors, description, contributors, license, links, icons, icon, banner, color })
}

/// The card of the `miracle.mod.toml` in a folder (a jar's contents, unpacked).
pub fn read_dir(root: &Path, warn: &mut dyn FnMut(String)) -> Result<Result<ModCard, String>, std::io::Error> {
    let text = std::fs::read_to_string(root.join(METADATA_FILE))?;
    let toml = match toml::parse(&text) {
        Ok(t) => t,
        Err(e) => return Ok(Err(format!("{METADATA_FILE}: {e}"))),
    };
    Ok(read(&toml, None, &|p: &str| root.join(p).is_file(), warn))
}

/// Writes `mcmod.info` next to the `miracle.mod.toml` in `root`, unless one is there already.
pub fn mirror(root: &Path, mcversion: Option<&str>, warn: &mut dyn FnMut(String)) -> Result<Result<Option<String>, String>, std::io::Error> {
    if root.join(MIRROR).exists() {
        return Ok(Ok(None));
    }
    let card = match read_dir(root, warn)? {
        Ok(c) => c,
        Err(e) => return Ok(Err(e)),
    };
    let info = card.mcmod_info(mcversion);
    std::fs::write(root.join(MIRROR), &info)?;
    Ok(Ok(Some(info)))
}

impl ModCard {
    pub fn homepage(&self) -> Option<&String> {
        self.links.get("homepage").or_else(|| self.links.get("source"))
    }

    pub fn mcmod_info(&self, mcversion: Option<&str>) -> String {
        let field = |k: &str, v: &str| format!("    \"{k}\": {}", json(v));
        let mut fields = vec![field("modid", &self.id), field("name", &self.name), field("description", &self.description), field("version", &self.version)];
        if let Some(mc) = mcversion.filter(|m| !m.is_empty()) {
            fields.push(field("mcversion", mc));
        }
        if let Some(h) = self.homepage() {
            fields.push(field("url", h));
        }
        fields.push(format!("    \"authorList\": [{}]", self.authors.iter().map(|a| json(a)).collect::<Vec<_>>().join(", ")));
        if !self.contributors.is_empty() {
            fields.push(field("credits", &self.contributors.iter().map(|c| c.to_string()).collect::<Vec<_>>().join(", ")));
        }
        if let Some(i) = &self.icon {
            fields.push(field("logoFile", i));
        }
        format!("[\n  {{\n{}\n  }}\n]\n", fields.join(",\n"))
    }
}

/// One line, at most `width` characters (UTF-16 units, as Java counts), cut at a word.
pub fn shortly(text: &str, width: usize) -> String {
    let mut line: Vec<u16> = jstr::strip(text).encode_utf16().collect();
    let mut cut = false;
    if let Some(nl) = line.iter().position(|&u| u == b'\n' as u16) {
        cut = true;
        line = jstr::strip(&String::from_utf16_lossy(&line[..nl])).encode_utf16().collect();
    }
    if line.len() > width {
        // lastIndexOf(' ', width - 3)
        let from = (width - 3).min(line.len() - 1);
        let space = (0..=from).rev().find(|&i| line[i] == b' ' as u16);
        let end = match space {
            Some(s) if s > width / 2 => s,
            _ => width - 3,
        };
        line.truncate(end);
        cut = true;
    }
    let s = String::from_utf16_lossy(&line);
    if cut {
        // replaceAll("[\\s,;:.\\-]+$", "")
        let t = s.trim_end_matches(|c: char| matches!(c, ' ' | '\t' | '\n' | '\u{000B}' | '\u{000C}' | '\r' | ',' | ';' | ':' | '.' | '-'));
        format!("{t}...")
    } else {
        s
    }
}

/// ModCard.json: a JSON string.
pub fn json(s: &str) -> String {
    crate::json::quoted(s)
}

fn is_size(s: &str) -> bool {
    let b = s.as_bytes();
    !b.is_empty() && b.len() <= 5 && (b'1'..=b'9').contains(&b[0]) && b.iter().all(|c| c.is_ascii_digit())
}

fn path(p: &str, what: &str, in_jar: &dyn Fn(&str) -> bool, warn: &mut dyn FnMut(String)) -> Option<String> {
    let path = p.trim_start_matches('/').to_string();
    if !in_jar(&path) {
        warn(format!("{what} = \"{path}\", but the jar has no such file. Faceless, then."));
        return None;
    }
    Some(path)
}

fn string(toml: &Doc, where_: &str, key: &str, alias: Option<&str>) -> Result<Option<String>, String> {
    let k = match alias {
        Some(a) if toml.contains_key(a) => a,
        _ => key,
    };
    match toml.get(k) {
        None => Ok(None),
        Some(Value::Str(s)) => Ok(if jstr::is_blank(s) { None } else { Some(s.clone()) }),
        Some(_) => Err(format!("{where_}, {k}: a string, {k} = \"...\"")),
    }
}

/// `new URI(url)` has an http(s) scheme and a host: java.net.URI's rules, as far as a link needs them.
pub fn web(url: &str) -> bool {
    // characters java.net.URI refuses anywhere (outside escapes): controls, space and a few marks
    if url.is_empty() || url.chars().any(|c| c.is_control() || matches!(c, ' ' | '"' | '<' | '>' | '\\' | '^' | '`' | '{' | '|' | '}')) {
        return false;
    }
    let Some(colon) = url.find(':') else { return false };
    let scheme = &url[..colon];
    let scheme_ok = scheme.chars().next().is_some_and(|c| c.is_ascii_alphabetic())
        && scheme.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '+' | '-' | '.'));
    if !scheme_ok || url.find(['/', '?', '#']).is_some_and(|i| i < colon) {
        return false;
    }
    if !scheme.eq_ignore_ascii_case("https") && !scheme.eq_ignore_ascii_case("http") {
        return false;
    }
    let Some(rest) = url[colon + 1..].strip_prefix("//") else { return false };
    let end = rest.find(['/', '?', '#']).unwrap_or(rest.len());
    let authority = &rest[..end];
    // a bad % escape anywhere makes it no URI at all
    if !percent_ok(url) {
        return false;
    }
    let host_port = authority.rsplit_once('@').map(|(_, h)| h).unwrap_or(authority);
    let host = if host_port.starts_with('[') {
        match host_port.find(']') {
            Some(i) => {
                let after = &host_port[i + 1..];
                if !(after.is_empty() || after.starts_with(':') && after[1..].chars().all(|c| c.is_ascii_digit())) {
                    return false;
                }
                &host_port[..=i]
            }
            None => return false,
        }
    } else {
        match host_port.rsplit_once(':') {
            Some((h, port)) if port.chars().all(|c| c.is_ascii_digit()) => h,
            Some(_) => return false,
            None => host_port,
        }
    };
    if host.starts_with('[') {
        return host.len() > 2;
    }
    hostname(host)
}

/// RFC 2396's hostname, as java.net.URI parses one (else the authority is "registry based": no host).
fn hostname(h: &str) -> bool {
    if h.is_empty() {
        return false;
    }
    let h = h.strip_suffix('.').unwrap_or(h);
    h.split('.').all(|label| {
        !label.is_empty()
            && label.chars().all(|c| c.is_ascii_alphanumeric() || c == '-')
            && !label.starts_with('-')
            && !label.ends_with('-')
    }) && h.rsplit('.').next().is_some_and(|top| top.starts_with(|c: char| c.is_ascii_alphabetic()) || h.split('.').all(|l| l.chars().all(|c| c.is_ascii_digit())))
}

fn percent_ok(s: &str) -> bool {
    let b = s.as_bytes();
    let mut i = 0;
    while i < b.len() {
        if b[i] == b'%' {
            if !(b.get(i + 1).is_some_and(|c| c.is_ascii_hexdigit()) && b.get(i + 2).is_some_and(|c| c.is_ascii_hexdigit())) {
                return false;
            }
            i += 3;
        } else {
            i += 1;
        }
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn card(text: &str) -> (Result<ModCard, String>, Vec<String>) {
        let t = toml::parse(text).unwrap();
        let mut w = vec![];
        let c = read(&t, Some("x.jar"), &|p: &str| p == "icon.png", &mut |s| w.push(s));
        (c, w)
    }

    #[test]
    fn links_are_web_addresses() {
        assert!(web("https://example.org"));
        assert!(web("https://example.org/ödd"));
        assert!(web("http://localhost:8080/x"));
        assert!(web("HTTPS://a.b"));
        assert!(!web("discord.gg/card"));
        assert!(!web("ftp://example.org"));
        assert!(!web("https://"));
        assert!(!web("https://exa mple.org"));
        assert!(!web("https:///path"));
        assert!(!web("https://under_score.org"));
        assert!(web("https://[::1]/"));
        assert!(!web("https://example.org/%zz"));
    }

    #[test]
    fn cards_as_the_loader_reads_them() {
        let (c, w) = card("id = \"a\"\nlinks = { homepage = \"https://h.org\", discord = \"discord.gg/x\" }\nicon = { 16 = \"nope.png\", 128 = \"/icon.png\" }\ncolor = \"#D4AF37\"\ncontributors = [\"Ann: art\", \"Bo\"]\n");
        let c = c.unwrap();
        assert_eq!(c.icon.as_deref(), Some("icon.png"));
        assert_eq!(c.color.as_deref(), Some("#d4af37"));
        assert_eq!(c.contributors.iter().map(|c| c.to_string()).collect::<Vec<_>>(), ["Ann (art)", "Bo"]);
        assert_eq!(w, [
            "x.jar: miracle.mod.toml, links.discord = \"discord.gg/x\" isn't an http(s) address. Dropped.",
            "x.jar: icon.16 = \"nope.png\", but the jar has no such file. Faceless, then."
        ]);
        assert_eq!(card("icon = { big = \"icon.png\" }").0.unwrap_err(),
            "x.jar: miracle.mod.toml, icon = { big = ... }: sizes are pixels, { 16 = \"icon16.png\", 128 = \"icon.png\" }");
        assert_eq!(card("description = [\"a\"]").0.unwrap_err(), "x.jar: miracle.mod.toml, description: a string, description = \"...\"");
        assert_eq!(card("contributors = [\": the idea\"]").0.unwrap_err(),
            "x.jar: miracle.mod.toml, contributors = [..., \": the idea\"]: a contributor needs a name");
        assert_eq!(card("gospel = \"a\"\ndescription = \"b\"").0.unwrap_err(),
            "x.jar: miracle.mod.toml has both description and gospel: they are one key (gospel is description's other name). Keep one.");
    }

    #[test]
    fn mcmod_info_is_the_loaders() {
        let (c, _) = card("id = \"a\"\nname = \"Q \\\"x\\\"\"\nauthors = [\"Zoë\"]\nlinks = { source = \"https://s.org\" }\nicon = \"icon.png\"\n");
        assert_eq!(c.unwrap().mcmod_info(Some("26.3")),
            "[\n  {\n    \"modid\": \"a\",\n    \"name\": \"Q \\\"x\\\"\",\n    \"description\": \"\",\n    \"version\": \"0.0.0\",\n    \"mcversion\": \"26.3\",\n    \"url\": \"https://s.org\",\n    \"authorList\": [\"Zoë\"],\n    \"logoFile\": \"icon.png\"\n  }\n]\n");
    }

    #[test]
    fn shortly_cuts_at_a_word() {
        assert_eq!(shortly("Hammered on an anvil.\nTwice.", 92), "Hammered on an anvil...");
        assert_eq!(shortly("short", 40), "short");
        assert_eq!(shortly("aaaa bbbb cccc dddd eeee ffff", 16), "aaaa bbbb...");
    }
}
