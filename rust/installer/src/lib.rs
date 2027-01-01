//! MiracleLoader's installer, as a library: the launchers' formats, finding or downloading Java 25,
//! and the install and uninstall steps. The GUI, the headless mode and `miracle consecrate` all
//! come down to [`install`] and [`uninstall`].

pub mod detect;
pub mod error;
pub mod i18n;
pub mod ini;
pub mod java;
pub mod json;
pub mod mmc;
pub mod official;
pub mod payload;
pub mod procs;
pub mod releases;
pub mod repair;
#[cfg(test)]
pub(crate) mod testutil;
pub mod versions;

pub use detect::{Env, Kind, Launcher, Os};
pub use error::{Error, Result};
pub use i18n::{Lang, Msg};
pub use payload::{Extras, Payload};

use std::path::{Path, PathBuf};

/// What an install or uninstall reports as it goes.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Event {
    Step(Msg),
    Note(Msg),
    /// Bytes downloaded, of how many (0: unknown).
    Progress(u64, u64),
}

/// Where to install.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Target {
    /// A Prism or MultiMC instance's folder.
    Instance(PathBuf),
    /// A new Prism or MultiMC instance.
    NewInstance { name: String, minecraft: String },
    /// A Minecraft version in .minecraft.
    Version(String),
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum JavaChoice {
    /// Keep a Java 25 the launcher already has; else find one, else download Temurin 25.
    Auto,
    /// This Java (a home or its binary).
    Path(PathBuf),
    /// Change nothing about Java (what `consecrate` does).
    Leave,
}

#[derive(Clone, Debug)]
pub struct Request {
    pub launcher: Launcher,
    pub target: Target,
    pub extras: Extras,
    pub java: JavaChoice,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Outcome {
    /// What to pick in the launcher: the instance's or the profile's name.
    pub name: String,
    /// The instance's folder, or the profile's game folder.
    pub dir: PathBuf,
}

/// The launcher's processes that forbid touching its instances now ("name pid" each).
pub fn launcher_running(kind: Kind) -> Vec<String> {
    match kind {
        Kind::Prism => procs::running(&procs::prism_names()),
        Kind::MultiMC => procs::running(&procs::multimc_names()),
        Kind::Official => Vec::new(),
    }
}

pub fn install(req: &Request, payload: &Payload, events: &mut dyn FnMut(Event)) -> Result<Outcome> {
    let l = &req.launcher;
    events(Event::Step(msg!("s.check", l.root.display())));
    if l.kind == Kind::Official {
        let Target::Version(mc) = &req.target else {
            return Err(Error(msg!("e.noinstance", format!("{:?}", req.target))));
        };
        let name = official::install(&l.root, mc, payload, req.extras, &official::now_iso(), events)?;
        return Ok(Outcome { name, dir: official::game_dir(&l.root, mc) });
    }
    let running = launcher_running(l.kind);
    if !running.is_empty() {
        return Err(Error(msg!("e.running", Msg::new(l.kind.msg_key(), &[]), running.join(", "))));
    }
    let dir = match &req.target {
        Target::Instance(d) => d.clone(),
        Target::NewInstance { name, minecraft } => {
            events(Event::Step(msg!("s.create", name, minecraft)));
            let global = mmc::global_cfg(&l.root, l.kind);
            let automatic = l.kind == Kind::Prism
                && global.get_bool("AutomaticJavaSwitch").unwrap_or(false)
                && global.get_bool("AutomaticJavaDownload").unwrap_or(false);
            mmc::create_instance(&l.root, l.kind, name, minecraft, automatic)?
        }
        Target::Version(v) => return Err(Error(msg!("e.noinstance", v))),
    };
    let info = mmc::read_instance(&dir)?;
    if let Some(other) = &info.other_loader {
        return Err(Error(msg!("e.loader", info.name, other)));
    }
    // Java first: a failed download leaves the instance as it was.
    let minecraft = info.minecraft.clone().unwrap_or_default();
    java_for_instance(l, &dir, &minecraft, &req.java, events)?;
    mmc::install(&dir, payload, req.extras, events)?;
    Ok(Outcome { name: info.name, dir })
}

/// Makes sure the instance will have a Java 25 where MiracleLoader needs it:
/// - 26.x (the game itself asks for 25): the instance's Java must be 25 or newer. One it already
///   has is kept, as is Prism's own Java download when it's on; else the instance is set to one.
/// - older versions (1.21.11 asks for 21): the launcher starts the game on its Java and
///   `Resurrection` moves it to a 25, found by itself in the usual places, or named by
///   `-Dmiracle.java` in the instance's JVM arguments when the 25 is the launcher's own.
pub(crate) fn java_for_instance(
    l: &Launcher,
    dir: &Path,
    minecraft: &str,
    choice: &JavaChoice,
    events: &mut dyn FnMut(Event),
) -> Result<()> {
    let os = Os::current();
    let needs = versions::game_java(minecraft);
    let java = match choice {
        JavaChoice::Leave => return Ok(()),
        JavaChoice::Path(p) => {
            let j = java::from_path(p).filter(|j| j.major >= java::NEEDED);
            j.ok_or_else(|| Error(msg!("e.javapath", p.display())))?
        }
        JavaChoice::Auto => {
            if needs >= java::NEEDED {
                if let Some(j) = mmc::instance_java(dir).and_then(|p| java::from_path(&p)).filter(|j| j.major >= java::NEEDED) {
                    events(Event::Step(msg!("s.java.keep", j.home.display())));
                    return Ok(());
                }
                if l.kind == Kind::Prism && mmc::prism_fetches_java(&l.root, dir) {
                    events(Event::Step(msg!("s.java.keep", Msg::new("java.launcher", &[]))));
                    return Ok(());
                }
            }
            events(Event::Step(msg!("s.java.search")));
            match find_java(l, &Env::current()) {
                Some(j) => j,
                None => java::download_temurin(&l.root.join("java").join(java::DOWNLOAD_DIR), events)?,
            }
        }
    };
    if needs >= java::NEEDED {
        let bin = java.launcher_binary(os);
        let shown = cfg_path(&bin);
        events(Event::Step(msg!("s.java.set", shown)));
        mmc::set_java_path(dir, l.kind, &shown)
    } else {
        // Inside the launcher's folder: a path relative to the game folder (the working directory),
        // free of spaces and of the user's name, whatever alphabet it's in.
        let game = mmc::game_dir(dir);
        match relative_to(&java.home, &game) {
            Some(rel) if !rel.contains(' ') => {
                events(Event::Step(msg!("s.java.arg", rel, needs)));
                mmc::set_java_property(dir, &mmc::global_cfg(&l.root, l.kind), &rel)
            }
            _ => {
                // Elsewhere on the machine: Resurrection looks there by itself.
                events(Event::Step(msg!("s.java.arg", java.home.display(), needs)));
                Ok(())
            }
        }
    }
}

/// A Java 25 or newer the launcher can use: its own downloads first, then (not for a Flatpak, which
/// can't see them) the machine's. `MIRACLE_JAVA_SEARCH=launcher` looks only in the launcher's folder.
pub fn find_java(l: &Launcher, env: &Env) -> Option<java::Java> {
    if let Some(own) = java::best(&java::search(&[l.root.join("java")])) {
        return Some(own);
    }
    if l.flatpak || std::env::var("MIRACLE_JAVA_SEARCH").is_ok_and(|v| v == "launcher") {
        return None;
    }
    java::best(&java::search(&java::system_roots(env)))
}

/// Paths in launcher settings: forward slashes on every OS (Prism and MultiMC read them, and
/// backslashes would need escaping).
pub fn cfg_path(p: &Path) -> String {
    p.to_string_lossy().replace('\\', "/")
}

/// `target` relative to `from`, when both are under one root (`../../../java/x`), with `/`.
pub fn relative_to(target: &Path, from: &Path) -> Option<String> {
    let t: Vec<_> = target.components().collect();
    let f: Vec<_> = from.components().collect();
    let common = t.iter().zip(&f).take_while(|(a, b)| a == b).count();
    if common == 0 {
        return None;
    }
    let mut parts: Vec<String> = vec!["..".into(); f.len() - common];
    parts.extend(t[common..].iter().map(|c| c.as_os_str().to_string_lossy().into_owned()));
    Some(if parts.is_empty() { ".".into() } else { parts.join("/") })
}

pub fn uninstall(
    launcher: &Launcher,
    target: &Target,
    payload: &Payload,
    events: &mut dyn FnMut(Event),
) -> Result<(Outcome, bool)> {
    match (launcher.kind, target) {
        (Kind::Official, Target::Version(mc)) => {
            let had = official::uninstall(&launcher.root, mc, payload, events)?;
            Ok((Outcome { name: official::profile_name(mc), dir: official::game_dir(&launcher.root, mc) }, had))
        }
        (_, Target::Instance(dir)) => {
            let running = launcher_running(launcher.kind);
            if !running.is_empty() {
                return Err(Error(msg!("e.running", Msg::new(launcher.kind.msg_key(), &[]), running.join(", "))));
            }
            let info = mmc::read_instance(dir)?;
            let had = mmc::uninstall(dir, payload, events)?;
            Ok((Outcome { name: info.name, dir: dir.clone() }, had))
        }
        (_, t) => Err(Error(msg!("e.noinstance", format!("{t:?}")))),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn relative_paths() {
        let root = Path::new("/d/Prism");
        assert_eq!(
            relative_to(&root.join("java/miracle-temurin-25-jre"), &root.join("instances/X/.minecraft")).as_deref(),
            Some("../../../java/miracle-temurin-25-jre")
        );
        assert_eq!(cfg_path(Path::new("C:\\Users\\Иван\\javaw.exe")), "C:/Users/Иван/javaw.exe");
    }
}
