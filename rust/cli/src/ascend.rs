//! `miracle ascend modrinth|github` (alias `publish`): bakes the mod and publishes the jar as a new
//! version. The game versions it claims are exactly the ones the bake checked or baked for.
//! Tokens come from the environment only (MODRINTH_TOKEN; GITHUB_TOKEN, GH_TOKEN or `gh auth
//! token`), go to their own site and nowhere else (no redirects), and are never printed.

use std::io::Read;
use std::path::Path;
use std::time::Duration;

use indexmap::IndexMap;
use miracle_core::error::{At, Fail, Res};
use miracle_core::json::{self, Json};
use miracle_core::toml::{self, Value};
use miracle_core::{jstr, targets};

use crate::files::{self, relativize};
use crate::project::{self, Project, PROJECT_FILE};
use crate::{builder, heresy, VERSION};

const MODRINTH: &str = "https://api.modrinth.com/v2";
const GITHUB: &str = "https://api.github.com";

fn agent_name() -> String {
    format!("MiracleToolChain/{VERSION} (github.com/Hronosin/MiracleLoader)")
}

/// An ordered JSON-ish value for the requests, written as the Java tool writes them.
#[derive(Clone)]
enum V {
    S(String),
    B(bool),
    L(Vec<V>),
    M(IndexMap<String, V>),
}

fn s(x: impl Into<String>) -> V {
    V::S(x.into())
}

fn strs(v: &[String]) -> V {
    V::L(v.iter().map(|x| s(x.clone())).collect())
}

fn map<const N: usize>(kv: [(&str, V); N]) -> IndexMap<String, V> {
    kv.into_iter().map(|(k, v)| (k.to_string(), v)).collect()
}

struct Offering<'a> {
    project: &'a Project,
    jar: std::path::PathBuf,
    game_versions: Vec<String>,
    notes: String,
    kind: String,
}

impl Offering<'_> {
    fn title(&self) -> String {
        format!("{} {}", self.project.name, self.project.version)
    }
}

fn option(args: &mut Vec<String>, name: &str) -> Res<Option<String>> {
    let Some(i) = args.iter().position(|a| a == name) else { return Ok(None) };
    if i + 1 >= args.len() {
        return heresy(format!("{name} needs a value"));
    }
    let v = args.remove(i + 1);
    args.remove(i);
    Ok(Some(v))
}

fn take(args: &mut Vec<String>, name: &str) -> bool {
    match args.iter().position(|a| a == name) {
        Some(i) => {
            args.remove(i);
            true
        }
        None => false,
    }
}

pub fn run(dir: &Path, args: Vec<String>) -> Res<i32> {
    let mut rest = args;
    let dry = take(&mut rest, "--dry-run");
    let no_build = take(&mut rest, "--no-build");
    let draft = take(&mut rest, "--draft");
    let notes_file = option(&mut rest, "--notes")?;
    let message = option(&mut rest, "-m")?;
    let kind = option(&mut rest, "--type")?;
    let tag = option(&mut rest, "--tag")?;
    let repo = option(&mut rest, "--repo")?;
    let project_id = option(&mut rest, "--project")?;
    if rest.is_empty() || !["modrinth", "github"].contains(&rest[0].as_str()) {
        return heresy("ascend where? miracle ascend modrinth, or miracle ascend github");
    }
    let place = rest.remove(0);
    if !rest.is_empty() {
        return heresy(format!("ascend doesn't know [{}]. See miracle help.", rest.join(", ")));
    }
    if let Some(t) = &kind {
        if !["release", "beta", "alpha"].contains(&t.as_str()) {
            return heresy(format!("--type {t}: release, beta or alpha"));
        }
    }
    if notes_file.is_some() && message.is_some() {
        return heresy("--notes or -m, not both");
    }
    let p = project::find(dir)?;
    let settings = settings(&p)?;
    let jar = if no_build { p.jar() } else { builder::build(&p)? };
    if !jar.is_file() {
        return heresy(format!("Nothing to offer: {} doesn't exist. Bake first (or drop --no-build).", relativize(&p.dir, &jar)));
    }
    let versions = game_versions(&jar, &p.minecraft)?;
    let notes = match (&notes_file, &message) {
        (Some(f), _) => jstr::strip(&files::read(&p.dir.join(f))?).to_string(),
        (None, Some(m)) => m.clone(),
        _ => format!("{} {}.", p.name, p.version),
    };
    let o = Offering { project: &p, jar: jar.clone(), game_versions: versions.clone(), notes, kind: kind.unwrap_or_else(|| type_of(&p.version).into()) };
    println!("Ascending {} ({}) to {}", o.title(), o.kind, if place == "modrinth" { "Modrinth" } else { "GitHub" });
    println!("  jar:        {} ({})", relativize(&p.dir, &jar), files::human(std::fs::metadata(&jar).at(&jar)?.len()));
    println!("  Minecraft:  {}  (what the bake checked or baked, nothing more)", versions.join(", "));
    if place == "modrinth" {
        modrinth(&o, &settings, project_id, dry)
    } else {
        github(&o, &settings, repo, tag, draft, dry)
    }
}

// --- Modrinth -----------------------------------------------------------------------------------

fn modrinth(o: &Offering, settings: &toml::Doc, project_arg: Option<String>, dry: bool) -> Res<i32> {
    let project = project_arg.or_else(|| match settings.get("modrinth") {
        Some(Value::Str(s)) => Some(s.clone()),
        _ => None,
    });
    let Some(project) = project.filter(|p| !jstr::is_blank(p)) else {
        return heresy("Which Modrinth project? Create it on modrinth.com, then put modrinth = \"its-slug\" in miracle.project.toml (or pass --project its-slug).");
    };
    let loaders = strings(settings.get("modrinth_loaders"), &["miracle"]);
    let requires = strings(settings.get("modrinth_requires"), &[]);
    let api = env_or("MIRACLE_MODRINTH_API", MODRINTH);
    let deps: Vec<V> = requires.iter().map(|r| V::M(map([("project_id", s(r.clone())), ("dependency_type", s("required"))]))).collect();
    let file = files::name(&o.jar);
    let mut data = map([
        ("name", s(o.title())),
        ("version_number", s(o.project.version.clone())),
        ("changelog", s(o.notes.clone())),
        ("dependencies", V::L(deps)),
        ("game_versions", strs(&o.game_versions)),
        ("version_type", s(o.kind.clone())),
        ("loaders", strs(&loaders)),
        ("featured", V::B(true)),
        ("status", s("listed")),
        ("project_id", s(project.clone())),
        ("file_parts", V::L(vec![s("file")])),
        ("primary_file", s("file")),
    ]);
    println!(
        "  project:    {project}, loaders [{}]{}",
        loaders.join(", "),
        if requires.is_empty() { String::new() } else { format!(", requires [{}]", requires.join(", ")) }
    );
    if dry {
        println!("  --dry-run: this is what would go up, with {file} attached:");
        println!("{}", to_json(&V::M(data), "  "));
        return Ok(0);
    }
    let token = match std::env::var("MODRINTH_TOKEN") {
        Ok(t) if !jstr::is_blank(&t) => t,
        _ => {
            return heresy(
                "MODRINTH_TOKEN isn't set. Make a personal access token with the \"Create versions\" scope at modrinth.com/settings/pats, then: MODRINTH_TOKEN=... miracle ascend modrinth",
            )
        }
    };
    let mut known: Vec<String> = Vec::new();
    for l in parse(&get(&format!("{api}/tag/loader"))?)?.arr() {
        let n = l.str(&["name"]).unwrap_or_else(|| "null".into());
        if !known.contains(&n) {
            known.push(n);
        }
    }
    let unknown: Vec<&String> = loaders.iter().filter(|l| !known.contains(l)).collect();
    if !unknown.is_empty() {
        let names: Vec<String> = unknown.iter().map(|u| u.to_string()).collect();
        return heresy(format!(
            "Modrinth doesn't know the loader{}[{}] (it knows {}: {}).{}",
            if unknown.len() > 1 { "s " } else { " " },
            names.join(", "),
            known.len(),
            known.join(", "),
            if names.iter().any(|u| u == "miracle") {
                "\n  MiracleLoader isn't on Modrinth's list yet, and a version must name a loader from it.\n  Until it is, publish with: miracle ascend github\n  (If you know better, set modrinth_loaders = [...] in miracle.project.toml.)"
            } else {
                ""
            }
        ));
    }
    let mut listed: Vec<String> = Vec::new();
    for v in parse(&get(&format!("{api}/tag/game_version"))?)?.arr() {
        listed.push(v.str(&["version"]).unwrap_or_else(|| "null".into()));
    }
    let claimed: Vec<String> = o.game_versions.iter().filter(|v| listed.contains(v)).cloned().collect();
    let dropped: Vec<String> = o.game_versions.iter().filter(|v| !listed.contains(v)).cloned().collect();
    if !dropped.is_empty() {
        println!("  note: Modrinth doesn't list [{}] yet; left out", dropped.join(", "));
        data.insert("game_versions".into(), strs(&claimed));
    }
    if claimed.is_empty() {
        return heresy(format!("None of [{}] is a Minecraft version Modrinth knows.", o.game_versions.join(", ")));
    }
    let boundary = format!("miracle-{}", random_uuid());
    let mut body = Vec::new();
    part(&mut body, &boundary, "data", None, "application/json", to_json(&V::M(data), "").as_bytes());
    part(&mut body, &boundary, "file", Some(&file), "application/java-archive", &std::fs::read(&o.jar).at(&o.jar)?);
    body.extend_from_slice(format!("--{boundary}--\r\n").as_bytes());
    let req = agent()
        .post(&format!("{api}/version"))
        .set("Authorization", &token)
        .set("Content-Type", &format!("multipart/form-data; boundary={boundary}"))
        .timeout(Duration::from_secs(300));
    let (code, text) = send(req, Some(&body))?;
    if code / 100 != 2 {
        return heresy(format!("Modrinth refused (HTTP {code}): {}", reason(&text)));
    }
    let id = parse(&text)?.str(&["id"]).unwrap_or_else(|| "null".into());
    println!("It has ascended: https://modrinth.com/mod/{project}/version/{id}");
    Ok(0)
}

// --- GitHub -------------------------------------------------------------------------------------

fn github(o: &Offering, settings: &toml::Doc, repo_arg: Option<String>, tag_arg: Option<String>, draft: bool, dry: bool) -> Res<i32> {
    let repo = repo_arg.or_else(|| match settings.get("github") {
        Some(Value::Str(s)) => Some(s.clone()),
        _ => None,
    });
    let ok = |r: &str| {
        let mut parts = r.split('/');
        let good = |x: Option<&str>| x.is_some_and(|x| !x.is_empty() && x.chars().all(|c| c.is_ascii_alphanumeric() || "_.-".contains(c)));
        good(parts.next()) && good(parts.next()) && parts.next().is_none()
    };
    let Some(repo) = repo.filter(|r| ok(r)) else {
        return heresy("Which repository? Put github = \"you/your-mod\" in miracle.project.toml (or pass --repo you/your-mod).");
    };
    let tag = tag_arg.unwrap_or_else(|| format!("v{}", o.project.version));
    let api = env_or("MIRACLE_GITHUB_API", GITHUB);
    let body = format!(
        "{}\n\n---\nChecked against Minecraft {} by `miracle bake`. Needs MiracleLoader{}.\n\n_Ascended with MiracleToolChain {VERSION}._",
        o.notes,
        o.game_versions.join(", "),
        if o.project.uses_toolchain() { " and MiracleToolChain" } else { "" }
    );
    let release = V::M(map([
        ("tag_name", s(tag.clone())),
        ("name", s(o.title())),
        ("body", s(body)),
        ("draft", V::B(draft)),
        ("prerelease", V::B(o.kind != "release")),
    ]));
    println!("  repository: {repo}, tag {tag}{}", if draft { " (draft)" } else { "" });
    if dry {
        println!("  --dry-run: this is what would go up, with {} attached:", files::name(&o.jar));
        println!("{}", to_json(&release, "  "));
        return Ok(0);
    }
    let token = github_token()?;
    let auth = |r: ureq::Request| {
        r.set("Authorization", &format!("Bearer {token}")).set("Accept", "application/vnd.github+json").set("X-GitHub-Api-Version", "2022-11-28")
    };
    let req = auth(agent().post(&format!("{api}/repos/{repo}/releases"))).set("Content-Type", "application/json");
    let (code, text) = send(req, Some(to_json(&release, "").as_bytes()))?;
    if code != 201 {
        let mut why = reason(&text);
        if code == 422 && why.contains("already_exists") {
            why = format!("a release for {tag} already exists. Bump the version, or pass --tag.");
        }
        return heresy(format!("GitHub refused the release (HTTP {code}): {why}"));
    }
    let created = parse(&text)?;
    let mut upload = created.str(&["upload_url"]);
    if let Some(u) = &upload {
        if let Some(b) = u.find('{') {
            upload = Some(u[..b].to_string());
        }
    }
    let html = created.str(&["html_url"]).unwrap_or_else(|| "null".into());
    let Some(upload) = upload.filter(|u| u.starts_with("https://uploads.github.com/")) else {
        return heresy(format!(
            "GitHub made the release, but named an upload address that isn't GitHub's: {}",
            created.str(&["upload_url"]).map(|u| u[..u.find('{').unwrap_or(u.len())].to_string()).unwrap_or_else(|| "null".into())
        ));
    };
    let name = files::name(&o.jar);
    let req = auth(agent().post(&format!("{upload}?name={}", url_encode(&name))))
        .set("Content-Type", "application/java-archive")
        .timeout(Duration::from_secs(300));
    let (code, text) = send(req, Some(&std::fs::read(&o.jar).at(&o.jar)?))?;
    if code != 201 {
        return heresy(format!("The release exists, but GitHub refused the jar (HTTP {code}): {}. Attach it by hand: {html}", reason(&text)));
    }
    println!("It has ascended: {html}");
    Ok(0)
}

fn github_token() -> Res<String> {
    for var in ["GITHUB_TOKEN", "GH_TOKEN"] {
        if let Ok(t) = std::env::var(var) {
            if !jstr::is_blank(&t) {
                return Ok(jstr::strip(&t).to_string());
            }
        }
    }
    if let Ok(out) = std::process::Command::new("gh").args(["auth", "token"]).stderr(std::process::Stdio::inherit()).output() {
        let t = jstr::strip(&String::from_utf8_lossy(&out.stdout)).to_string();
        if out.status.success() && !t.is_empty() {
            return Ok(t);
        }
    }
    heresy("No GitHub token. Set GITHUB_TOKEN (a token with Contents: write on the repository), or log in with the GitHub CLI: gh auth login")
}

// --- what the bake vouches for ------------------------------------------------------------------

/// The versions the jar was compiled against, checked against or baked for, newest first.
pub fn game_versions(jar: &Path, primary: &str) -> Res<Vec<String>> {
    let mut out: Vec<String> = vec![primary.to_string()];
    let f = std::fs::File::open(jar).at(jar)?;
    let mut z = zip::ZipArchive::new(f).map_err(|e| Fail::io(format!("{}: {e}", jar.display())))?;
    if let Ok(mut e) = z.by_name("META-INF/miracle/bake.toml") {
        let mut text = Vec::new();
        e.read_to_end(&mut text).at(jar)?;
        let bake = match toml::parse(&String::from_utf8_lossy(&text)) {
            Ok(b) => b,
            Err(ex) => return heresy(format!("{} has a broken bake.toml: {ex}", files::name(jar))),
        };
        for v in strings(bake.get("checked"), &[]).into_iter().chain(strings(bake.get("baked"), &[])) {
            if !out.contains(&v) {
                out.push(v);
            }
        }
    }
    // a stable sort, newest first, as List.sort with a reversed comparator
    out.sort_by(|a, b| targets::compare(b, a));
    Ok(out)
}

/// 1.0.0-beta.2 is a beta, 0.3-alpha an alpha, 2.0-rc1 a beta, the rest releases.
pub fn type_of(version: &str) -> &'static str {
    let v = version.to_lowercase();
    if v.contains("alpha") || v.contains("snapshot") {
        "alpha"
    } else if v.contains("beta") || v.contains("-rc") || v.contains("pre") {
        "beta"
    } else {
        "release"
    }
}

// --- plumbing -----------------------------------------------------------------------------------

fn settings(p: &Project) -> Res<toml::Doc> {
    let f = p.dir.join(PROJECT_FILE);
    toml::parse(&files::read(&f)?).or_else(|e| heresy(format!("{PROJECT_FILE}: {e}")))
}

fn strings(v: Option<&Value>, fallback: &[&str]) -> Vec<String> {
    match v {
        Some(Value::List(l)) => l.clone(),
        _ => fallback.iter().map(|x| x.to_string()).collect(),
    }
}

fn env_or(name: &str, fallback: &str) -> String {
    match std::env::var(name) {
        Ok(v) if !jstr::is_blank(&v) => v.trim_end_matches('/').to_string(),
        _ => fallback.to_string(),
    }
}

/// No redirects: every request here may carry a token, and a token goes only where we sent it.
fn agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .redirects(0)
        .timeout_connect(Duration::from_secs(20))
        .timeout(Duration::from_secs(60))
        .user_agent(&agent_name())
        .build()
}

fn send(req: ureq::Request, body: Option<&[u8]>) -> Res<(u16, String)> {
    let r = match body {
        Some(b) => req.send_bytes(b),
        None => req.call(),
    };
    match r {
        Ok(resp) => {
            let code = resp.status();
            Ok((code, resp.into_string().unwrap_or_default()))
        }
        Err(ureq::Error::Status(code, resp)) => Ok((code, resp.into_string().unwrap_or_default())),
        Err(e) => Err(Fail::io(miracle_core::http::describe(&e))),
    }
}

fn get(url: &str) -> Res<String> {
    let (code, text) = send(agent().get(url), None)?;
    if code != 200 {
        return Err(Fail::io(format!("HTTP {code} for {url}")));
    }
    Ok(text)
}

fn parse(text: &str) -> Res<Json> {
    json::parse(text).map_err(|e| Fail::io(e.0))
}

fn part(out: &mut Vec<u8>, boundary: &str, name: &str, filename: Option<&str>, kind: &str, content: &[u8]) {
    let head = format!(
        "--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"{}\r\nContent-Type: {kind}\r\n\r\n",
        filename.map(|f| format!("; filename=\"{}\"", f.replace('"', ""))).unwrap_or_default()
    );
    out.extend_from_slice(head.as_bytes());
    out.extend_from_slice(content);
    out.extend_from_slice(b"\r\n");
}

/// The error message in an API's JSON answer, or the answer itself.
fn reason(body: &str) -> String {
    if let Ok(j) = json::parse(body) {
        for key in ["description", "message", "error"] {
            if let Some(Json::Str(s)) = j.get(&[key]) {
                return match j.get(&["errors"]) {
                    None => s.clone(),
                    Some(e) => format!("{s} {}", e.java_string()),
                };
            }
        }
    }
    if jstr::jlen(body) > 400 {
        format!("{}...", jstr::jprefix(body, 400))
    } else {
        body.to_string()
    }
}

/// URLEncoder.encode(s, UTF_8).
fn url_encode(s: &str) -> String {
    let mut out = String::new();
    for b in s.bytes() {
        match b {
            b'a'..=b'z' | b'A'..=b'Z' | b'0'..=b'9' | b'.' | b'-' | b'*' | b'_' => out.push(b as char),
            b' ' => out.push('+'),
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

fn random_uuid() -> String {
    let mut b = [0u8; 16];
    if std::fs::File::open("/dev/urandom").and_then(|mut f| f.read_exact(&mut b)).is_err() {
        let t = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_nanos()).unwrap_or(0);
        let x = t ^ (std::process::id() as u128) << 64;
        b = x.to_le_bytes();
    }
    b[6] = (b[6] & 0x0f) | 0x40;
    b[8] = (b[8] & 0x3f) | 0x80;
    let h = miracle_core::http::hex(&b);
    format!("{}-{}-{}-{}-{}", &h[..8], &h[8..12], &h[12..16], &h[16..20], &h[20..])
}

/// JSON of maps, lists, strings and booleans; a non-empty indent pretty-prints, lists on one line.
fn to_json(v: &V, indent: &str) -> String {
    let mut sb = String::new();
    write(&mut sb, v, !indent.is_empty(), "");
    if indent.is_empty() {
        sb
    } else {
        format!("{indent}{}", sb.replace('\n', &format!("\n{indent}")))
    }
}

fn write(sb: &mut String, v: &V, pretty: bool, at: &str) {
    let inner = format!("{at}  ");
    match v {
        V::M(m) => {
            sb.push('{');
            for (i, (k, val)) in m.iter().enumerate() {
                if i > 0 {
                    sb.push(',');
                }
                if pretty {
                    sb.push('\n');
                    sb.push_str(&inner);
                }
                quote(sb, k);
                sb.push_str(if pretty { ": " } else { ":" });
                write(sb, val, pretty, &inner);
            }
            if pretty && !m.is_empty() {
                sb.push('\n');
                sb.push_str(at);
            }
            sb.push('}');
        }
        V::L(l) => {
            sb.push('[');
            for (i, x) in l.iter().enumerate() {
                if i > 0 {
                    sb.push_str(if pretty { ", " } else { "," });
                }
                write(sb, x, false, &inner);
            }
            sb.push(']');
        }
        V::B(b) => sb.push_str(if *b { "true" } else { "false" }),
        V::S(x) => quote(sb, x),
    }
}

fn quote(sb: &mut String, s: &str) {
    sb.push('"');
    for c in s.chars() {
        match c {
            '"' => sb.push_str("\\\""),
            '\\' => sb.push_str("\\\\"),
            '\n' => sb.push_str("\\n"),
            '\r' => sb.push_str("\\r"),
            '\t' => sb.push_str("\\t"),
            c if (c as u32) < 0x20 => sb.push_str(&format!("\\u{:04x}", c as u32)),
            c => sb.push(c),
        }
    }
    sb.push('"');
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn types() {
        assert_eq!(type_of("1.0.0-beta.2"), "beta");
        assert_eq!(type_of("0.3-alpha"), "alpha");
        assert_eq!(type_of("2.0-rc1"), "beta");
        assert_eq!(type_of("1.0"), "release");
    }

    #[test]
    fn json_as_java() {
        let v = V::M(map([("a", s("x")), ("l", V::L(vec![V::M(map([("k", s("v"))])), s("y")])), ("e", V::L(vec![])), ("b", V::B(true))]));
        assert_eq!(to_json(&v, "  "), "  {\n    \"a\": \"x\",\n    \"l\": [{\"k\":\"v\"}, \"y\"],\n    \"e\": [],\n    \"b\": true\n  }");
        assert_eq!(to_json(&v, ""), "{\"a\":\"x\",\"l\":[{\"k\":\"v\"},\"y\"],\"e\":[],\"b\":true}");
    }

    #[test]
    fn encodes() {
        assert_eq!(url_encode("my mod+1.jar"), "my+mod%2B1.jar");
    }
}
