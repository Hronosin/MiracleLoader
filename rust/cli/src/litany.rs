//! `miracle litany` (alias `mods`): the mods in a mods folder, ours and other loaders', as a
//! table. `miracle hagiography` (alias `mod`): one mod's whole card.

use std::io::IsTerminal;
use std::path::{Path, PathBuf};

use miracle_core::cards::{self, Card};
use miracle_core::error::{Fail, Res};
use miracle_core::jstr;
use miracle_core::modcard;

use crate::{consecrate, files, heresy, project};

pub fn list(args: &[String], prism: Option<String>) -> Res<i32> {
    let folder = folder(args, prism)?;
    let cards: Vec<Card> = cards::jars(&folder).iter().map(|j| cards::read(j)).collect();
    let p = Paint::for_stdout();
    println!("{} ({})", p.bold(&format!("Mods in {}", folder.display())), cards.len());
    if cards.is_empty() {
        println!("  none: an empty folder, and a quiet one");
        return Ok(0);
    }
    let (mut w_name, mut w_version, mut w_id, mut w_loader) = (4, 7, 2, 6);
    for c in &cards {
        w_name = w_name.max(32.min(jstr::jlen(&c.name)));
        w_version = w_version.max(16.min(jstr::jlen(&c.version)));
        w_id = w_id.max(28.min(jstr::jlen(&c.id)));
        w_loader = w_loader.max(jstr::jlen(&c.loader));
    }
    let head = format!("  {}  {}  {}  {}  BY", pad("NAME", w_name), pad("VERSION", w_version), pad("ID", w_id), pad("LOADER", w_loader));
    println!("{}", p.dim(jstr::strip_trailing(&head)));
    let width = width();
    for c in &cards {
        let by = c.authors.join(", ");
        println!(
            "  {}  {}  {}  {}{}",
            p.bold(&pad(&cut(&c.name, w_name), w_name)),
            pad(&cut(&c.version, w_version), w_version),
            pad(&cut(&c.id, w_id), w_id),
            p.cyan(&if by.is_empty() { c.loader.clone() } else { pad(&c.loader, w_loader) }),
            if by.is_empty() { String::new() } else { format!("  {by}") }
        );
        if let Some(problem) = &c.problem {
            println!("      {}", p.red(problem));
        } else if !c.description.is_empty() {
            println!("      {}", p.dim(&modcard::shortly(&c.description, 40.max(width - 8))));
        }
        for w in &c.warnings {
            println!("      {}", p.red(&format!("! {w}")));
        }
    }
    Ok(0)
}

pub fn card(args: &[String], within: Option<String>, prism: Option<String>) -> Res<i32> {
    let Some(what) = args.first() else {
        return heresy("which mod? miracle hagiography <id or jar>  (alias: miracle mod)");
    };
    let given = PathBuf::from(what);
    let c = if what.ends_with(".jar") || given.is_file() {
        if !given.is_file() {
            return heresy(format!("no such jar: {}", given.display()));
        }
        cards::read(&given)
    } else {
        let folder = folder(&within.map(|i| vec![i]).unwrap_or_default(), prism)?;
        match cards::jars(&folder).iter().map(|j| cards::read(j)).find(|k| &k.id == what) {
            Some(c) => c,
            None => {
                return heresy(format!(
                    "no mod with the id '{what}' in {} (miracle litany lists them; --in <folder|instance> looks elsewhere)",
                    folder.display()
                ))
            }
        }
    };
    print(&c, &Paint::for_stdout());
    Ok(if c.problem.is_none() { 0 } else { 1 })
}

fn print(c: &Card, p: &Paint) {
    println!("{}  {}", p.bold(&c.name), c.version);
    println!("  {}  {}{}", c.id, p.cyan(&c.loader), p.dim(&format!(" ({}, {})", c.file, files::name(&c.jar))));
    if let Some(problem) = &c.problem {
        println!("  {}", p.red(problem));
    }
    for w in &c.warnings {
        println!("  {}", p.red(&format!("! {w}")));
    }
    if !c.description.is_empty() {
        for line in wrap(&c.description, 40.max(width() - 4)) {
            println!("  {line}");
        }
    }
    let mut rows: Vec<(String, String)> = Vec::new();
    if !c.authors.is_empty() {
        rows.push(("Authors".into(), c.authors.join(", ")));
    }
    if !c.contributors.is_empty() {
        rows.push(("Contributors".into(), c.contributors.join(", ")));
    }
    if let Some(l) = &c.license {
        rows.push(("License".into(), l.clone()));
    }
    let key_width = c.links.keys().map(|k| jstr::jlen(k)).max().unwrap_or(0);
    for (i, (k, v)) in c.links.iter().enumerate() {
        rows.push((if i == 0 { "Links".into() } else { String::new() }, format!("{}  {v}", pad(k, key_width))));
    }
    if let Some(i) = &c.icon {
        rows.push(("Icon".into(), format!("{i}{}", cards::size(&c.jar, i))));
    }
    if let Some(b) = &c.banner {
        rows.push(("Banner".into(), format!("{b}{}", cards::size(&c.jar, b))));
    }
    if let Some(col) = &c.color {
        rows.push(("Colour".into(), col.clone()));
    }
    if c.loader == "MiracleLoader" {
        let mirror = cards::Jar::open(&c.jar).map(|j| j.has(modcard::MIRROR)).unwrap_or(false);
        rows.push((
            "Launchers".into(),
            if mirror { "read its mcmod.info (Prism, MultiMC, ATLauncher)" } else { "see only the file name: no mcmod.info (miracle bake makes one)" }.into(),
        ));
    }
    if !rows.is_empty() {
        println!();
    }
    for (k, v) in rows {
        println!("  {}{v}", p.dim(&pad(&k, 13)));
    }
}

/// A folder of jars; a game folder (its mods/); a Prism instance, by folder or shown name; or,
/// with nothing given, ./mods, or the project's newest run/ folder's mods.
pub fn folder(args: &[String], prism: Option<String>) -> Res<PathBuf> {
    if args.is_empty() {
        let here = crate::cwd();
        if here.join("mods").is_dir() {
            return Ok(here.join("mods"));
        }
        match project::find(&here) {
            Ok(p) => {
                let run = p.dir.join("run");
                if run.is_dir() {
                    let newest = files::list(&run)?
                        .into_iter()
                        .filter(|d| d.join("mods").is_dir())
                        .max_by_key(|d| std::fs::metadata(d.join("mods")).and_then(|m| m.modified()).ok());
                    if let Some(n) = newest {
                        return Ok(n.join("mods"));
                    }
                }
            }
            Err(Fail::Heresy(_)) => {}
            Err(e) => return Err(e),
        }
        return heresy("which mods? miracle litany <mods folder | game folder | Prism instance>");
    }
    let what = args.join(" ");
    let p = PathBuf::from(&what);
    if p.is_dir() {
        if p.join("mods").is_dir() {
            return Ok(files::absolute(&p.join("mods")));
        }
        for game in [".minecraft", "minecraft"] {
            if p.join(game).join("mods").is_dir() {
                return Ok(files::absolute(&p.join(game).join("mods")));
            }
        }
        return Ok(files::absolute(&p));
    }
    let prism_dir = match consecrate::prism_data(prism.as_deref()) {
        Ok(d) => d,
        Err(Fail::Heresy(_)) => {
            return heresy(format!(
                "no folder {}, and no Prism Launcher to look for an instance called \"{what}\" in",
                files::absolute(&p).display()
            ))
        }
        Err(e) => return Err(e),
    };
    let instance = consecrate::find_instance(&prism_dir, &what)?;
    Ok(consecrate::game_dir(&instance).join("mods"))
}

fn pad(s: &str, w: usize) -> String {
    let n = jstr::jlen(s);
    if n >= w {
        s.to_string()
    } else {
        format!("{s}{}", " ".repeat(w - n))
    }
}

fn cut(s: &str, w: usize) -> String {
    if jstr::jlen(s) <= w {
        s.to_string()
    } else {
        format!("{}...", jstr::jprefix(s, w - 3))
    }
}

fn width() -> usize {
    match std::env::var("COLUMNS").unwrap_or_else(|_| "100".into()).parse::<i64>() {
        Ok(c) => c.clamp(60, 160) as usize,
        Err(_) => 100,
    }
}

/// Words to lines of at most `width` (Java's lengths).
fn wrap(text: &str, width: usize) -> Vec<String> {
    let mut out = Vec::new();
    for para in jstr::strip(text).split('\n') {
        let mut line = String::new();
        let words: Vec<&str> = split_blank(jstr::strip(para));
        for word in words {
            if !line.is_empty() && jstr::jlen(&line) + 1 + jstr::jlen(word) > width {
                out.push(std::mem::take(&mut line));
            }
            if !line.is_empty() {
                line.push(' ');
            }
            line.push_str(word);
        }
        out.push(line);
    }
    out
}

/// `s.split("\\s+")`: a leading blank run makes an empty first word; none at the end.
fn split_blank(s: &str) -> Vec<&str> {
    let mut parts: Vec<&str> = s.split([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']).filter(|w| !w.is_empty()).collect();
    if s.starts_with([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']) {
        parts.insert(0, "");
    }
    if parts.is_empty() {
        parts.push("");
    }
    parts
}

/// ANSI colour, only for a terminal and only without NO_COLOR.
pub struct Paint(bool);

impl Paint {
    pub fn for_stdout() -> Paint {
        let no = std::env::var("NO_COLOR").unwrap_or_default();
        Paint(no.is_empty() && std::io::stdout().is_terminal())
    }

    fn wrap(&self, code: &str, s: &str) -> String {
        if self.0 {
            format!("\u{1b}[{code}m{s}\u{1b}[0m")
        } else {
            s.to_string()
        }
    }

    pub fn bold(&self, s: &str) -> String {
        self.wrap("1", s)
    }

    pub fn dim(&self, s: &str) -> String {
        self.wrap("2", s)
    }

    pub fn cyan(&self, s: &str) -> String {
        self.wrap("36", s)
    }

    pub fn red(&self, s: &str) -> String {
        self.wrap("31", s)
    }
}

#[allow(dead_code)]
fn _unused(_: &Path) {}
