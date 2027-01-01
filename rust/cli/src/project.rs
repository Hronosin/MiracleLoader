//! A mod project: miracle.mod.toml (what the loader reads) plus miracle.project.toml (what the
//! toolchain reads).

use std::path::{Path, PathBuf};

use miracle_core::jstr;
use miracle_core::toml::{self, Doc, Value};

use crate::files;
use crate::heresy;
use miracle_core::error::Res;

pub const PROJECT_FILE: &str = "miracle.project.toml";
pub const MOD_FILE: &str = "miracle.mod.toml";

#[derive(Debug, Clone)]
pub struct Project {
    pub dir: PathBuf,
    pub id: String,
    pub name: String,
    pub version: String,
    pub minecraft: String,
    pub targets: Vec<String>,
    pub depends: Vec<String>,
    pub against: Vec<PathBuf>,
    pub launcher_mirror: bool,
}

/// The project in `start` or any parent folder.
pub fn find(start: &Path) -> Res<Project> {
    let mut d = Some(files::absolute(start));
    while let Some(dir) = d {
        if dir.join(PROJECT_FILE).is_file() {
            return load(&dir);
        }
        d = dir.parent().map(Path::to_path_buf);
    }
    heresy(format!("No {PROJECT_FILE} here or in any parent folder. Start one with: miracle genesis my-mod"))
}

fn strings(v: Option<&Value>) -> Option<Vec<String>> {
    match v {
        Some(Value::List(l)) => Some(l.clone()),
        _ => None,
    }
}

pub fn load(dir: &Path) -> Res<Project> {
    let project = read_toml(&dir.join(PROJECT_FILE))?;
    let m = read_toml(&dir.join(MOD_FILE))?;
    let minecraft = str_of(&project, "minecraft", PROJECT_FILE)?;
    let targets = strings(project.get("targets")).unwrap_or_else(|| vec![minecraft.clone()]);
    let depends = strings(m.get("depends")).unwrap_or_default();
    let mut against = Vec::new();
    if let Some(l) = strings(project.get("against")) {
        for o in l {
            let jar = files::normalize(&dir.join(&o));
            if !jar.is_file() {
                return heresy(format!(
                    "{PROJECT_FILE}: against = [..., \"{o}\"], but there's no such file. Put the other mod's jar there (libs/ is a good place)."
                ));
            }
            against.push(jar);
        }
    }
    if project.contains_key("launcher_mirror") && project.contains_key("reflection") {
        return heresy(format!(
            "{PROJECT_FILE} has both launcher_mirror and reflection: they are one key (reflection is launcher_mirror's other name). Keep one."
        ));
    }
    let mirror_key = if project.contains_key("reflection") { "reflection" } else { "launcher_mirror" };
    let mirror = match project.get(mirror_key) {
        None => true,
        Some(Value::Bool(b)) => *b,
        Some(other) => return heresy(format!("{PROJECT_FILE}: {mirror_key} = true or false, not {}", other.java_string())),
    };
    let id = str_of(&m, "id", MOD_FILE)?;
    let name = m.get("name").or(m.get("id")).map(Value::java_string).unwrap_or_else(|| "null".into());
    let version = m.get("version").map(Value::java_string).unwrap_or_else(|| "0.0.0".into());
    Ok(Project { dir: dir.to_path_buf(), id, name, version, minecraft, targets, depends, against, launcher_mirror: mirror })
}

fn dep_matches(d: &str, name: &str) -> bool {
    // name\s*(>=.*)?
    let d = jstr::strip(d);
    let Some(rest) = d.strip_prefix(name) else { return false };
    let rest = rest.trim_start_matches([' ', '\t', '\n', '\u{000B}', '\u{000C}', '\r']);
    rest.is_empty() || rest.starts_with(">=")
}

impl Project {
    pub fn uses_toolchain(&self) -> bool {
        self.uses_horizon() || self.depends.iter().any(|d| dep_matches(d, "miracle-toolchain"))
    }

    pub fn uses_horizon(&self) -> bool {
        self.depends.iter().any(|d| dep_matches(d, "event-horizon") || dep_matches(d, "event-horizon@experimental"))
    }

    pub fn horizon_experimental(&self) -> bool {
        self.depends.iter().any(|d| dep_matches(d, "event-horizon@experimental"))
    }

    pub fn build_dir(&self) -> PathBuf {
        self.dir.join("build")
    }

    pub fn jar(&self) -> PathBuf {
        self.build_dir().join(format!("{}-{}.jar", self.id, self.version))
    }
}

pub fn read_toml(file: &Path) -> Res<Doc> {
    if !file.is_file() {
        return heresy(format!("Missing {}", file.display()));
    }
    let text = files::read(file)?;
    toml::parse(&text).or_else(|e| heresy(format!("{}: {e}", files::name(file))))
}

fn str_of(t: &Doc, key: &str, file: &str) -> Res<String> {
    match t.get(key) {
        Some(Value::Str(s)) if !jstr::is_blank(s) => Ok(s.clone()),
        _ => heresy(format!("{file} needs {key} = \"...\"")),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn depends() {
        assert!(dep_matches("miracle-toolchain>=1.0.0", "miracle-toolchain"));
        assert!(dep_matches(" miracle-toolchain ", "miracle-toolchain"));
        assert!(!dep_matches("miracle-toolchainx", "miracle-toolchain"));
        assert!(dep_matches("event-horizon@experimental >= 1.2", "event-horizon@experimental"));
        assert!(!dep_matches("event-horizon@experimental", "event-horizon"));
    }
}
