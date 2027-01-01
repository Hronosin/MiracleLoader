//! An instance that came from another machine: what in its instance.cfg can't work here, and
//! putting it right. A Prism or MultiMC instance is a folder anyone can zip and send, and the
//! folder keeps the sender's settings: a wrapper command their system has (`taskset` on Linux,
//! which Windows doesn't), the path of their Java, a `-Dmiracle.java` pointing into their launcher.
//! Each stops the game before it starts, with an error that names none of this.
//!
//! [`share`] is the other side: the instance zipped without any of it, for the friend to import.

use crate::detect::{Kind, Launcher};
use crate::error::{fs, Error, Result};
use crate::ini::Ini;
use crate::{mmc, msg, Event, JavaChoice};
use std::io::Write;
use std::path::{Path, PathBuf};

/// The instance's own commands (used when `OverrideCommands` is on).
pub const COMMANDS: &[&str] = &["PreLaunchCommand", "WrapperCommand", "PostExitCommand", "PreLoadCommand"];

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Problem {
    /// A command whose program isn't on this system: (the setting, the command).
    Command(String, String),
    /// The instance is set to a Java that isn't there.
    Java(String),
    /// `-Dmiracle.java=` in the JVM arguments, pointing where there's no Java.
    JavaArg(String),
}

impl Problem {
    pub fn msg(&self) -> crate::Msg {
        match self {
            Problem::Command(key, command) => msg!("r.command", command, program(command).unwrap_or_default(), key),
            Problem::Java(path) => msg!("r.java", path),
            Problem::JavaArg(path) => msg!("r.javaarg", path),
        }
    }
}

/// What in the instance's settings can't work on this machine. A Flatpak launcher runs in its own
/// sandbox, with programs and Javas this side can't see: there only paths into the home folder count.
pub fn check(launcher: &Launcher, instance: &Path) -> Vec<Problem> {
    let cfg = mmc::instance_cfg(instance);
    let path = std::env::var_os("PATH").unwrap_or_default();
    check_with(launcher, instance, &cfg, &|p| found_program(p, &path))
}

fn check_with(launcher: &Launcher, instance: &Path, cfg: &Ini, has_program: &dyn Fn(&str) -> bool) -> Vec<Problem> {
    let mut out = Vec::new();
    let sandboxed = |p: &str| launcher.flatpak && !p.starts_with('~') && !home_path(p);
    if cfg.get_bool("OverrideCommands").unwrap_or(false) {
        for key in COMMANDS {
            let Some(command) = cfg.get(key).filter(|c| !c.trim().is_empty()) else { continue };
            let Some(prog) = program(&command) else { continue };
            if prog.starts_with('$') || prog.contains("$INST") || sandboxed(&prog) {
                continue;
            }
            if !has_program(&prog) {
                out.push(Problem::Command(key.to_string(), command));
            }
        }
    }
    if let Some(p) = mmc::instance_java(instance) {
        let shown = p.to_string_lossy().into_owned();
        let p = if p.is_relative() { launcher.root.join(&p) } else { p };
        if !p.is_file() && !sandboxed(&shown) {
            out.push(Problem::Java(shown));
        }
    }
    if let Some(home) = java_arg(cfg) {
        let p = PathBuf::from(&home);
        let p = if p.is_relative() { mmc::game_dir(instance).join(p) } else { p };
        if !p.is_dir() && !sandboxed(&home) {
            out.push(Problem::JavaArg(home));
        }
    }
    out
}

fn home_path(p: &str) -> bool {
    std::env::var_os("HOME").is_some_and(|h| !h.is_empty() && Path::new(p).starts_with(h))
}

/// `-Dmiracle.java=` in the instance's own JVM arguments.
fn java_arg(cfg: &Ini) -> Option<String> {
    if !cfg.get_bool("OverrideJavaArgs").unwrap_or(false) {
        return None;
    }
    cfg.get("JvmArgs")?.split_whitespace().find_map(|a| a.strip_prefix("-Dmiracle.java=").map(str::to_string))
}

/// The program a command runs: its first word, quotes taken off.
pub fn program(command: &str) -> Option<String> {
    let c = command.trim();
    let first = if let Some(rest) = c.strip_prefix('"') {
        rest.split('"').next()?
    } else if let Some(rest) = c.strip_prefix('\'') {
        rest.split('\'').next()?
    } else {
        c.split_whitespace().next()?
    };
    (!first.is_empty()).then(|| first.to_string())
}

/// A program by path, or by name on `PATH` (on Windows also with .exe, .bat, .cmd, .com).
pub fn found_program(name: &str, path: &std::ffi::OsStr) -> bool {
    let exts: &[&str] = if cfg!(windows) { &["", ".exe", ".bat", ".cmd", ".com"] } else { &[""] };
    let p = Path::new(name);
    if p.components().count() > 1 || p.is_absolute() {
        return exts.iter().any(|e| PathBuf::from(format!("{name}{e}")).is_file());
    }
    std::env::split_paths(path).any(|dir| exts.iter().any(|e| dir.join(format!("{name}{e}")).is_file()))
}

/// Puts the problems right: a command that can't run is taken out (and the instance's commands
/// turned off when none is left); a missing Java gives way to the launcher's choice, and where
/// MiracleLoader is installed, to a Java 25 this machine has, found or downloaded as installing
/// would. Nothing the installer recorded for uninstalling is touched.
pub fn fix(launcher: &Launcher, instance: &Path, problems: &[Problem], events: &mut dyn FnMut(Event)) -> Result<()> {
    let cfg_file = instance.join("instance.cfg");
    let mut cfg = mmc::instance_cfg(instance);
    let mut java_gone = false;
    for p in problems {
        match p {
            Problem::Command(key, command) => {
                events(Event::Step(msg!("r.fix.command", key, command)));
                cfg.remove(key);
                if COMMANDS.iter().all(|k| cfg.get(k).is_none_or(|c| c.trim().is_empty())) {
                    cfg.set("OverrideCommands", "false");
                }
            }
            Problem::Java(path) => {
                events(Event::Step(msg!("r.fix.java", path)));
                unpin_java(&mut cfg, launcher.kind);
                java_gone = true;
            }
            Problem::JavaArg(path) => {
                events(Event::Step(msg!("r.fix.javaarg", path)));
                drop_java_arg(&mut cfg);
                java_gone = true;
            }
        }
    }
    fs::write(&cfg_file, cfg.write())?;
    let info = mmc::read_instance(instance)?;
    if java_gone && info.miracle.is_some() {
        let minecraft = info.minecraft.unwrap_or_default();
        crate::java_for_instance(launcher, instance, &minecraft, &JavaChoice::Auto, events)?;
    }
    Ok(())
}

/// Java back to the launcher's: no path of its own, and in Prism its automatic choice.
fn unpin_java(cfg: &mut Ini, kind: Kind) {
    for k in ["OverrideJavaLocation", "OverrideJava"] {
        if cfg.get(k).is_some() {
            cfg.set(k, "false");
        }
    }
    cfg.remove("JavaPath");
    for k in mmc::JAVA_PROBE_KEYS {
        cfg.remove(k);
    }
    if kind == Kind::Prism {
        cfg.set("AutomaticJava", "true");
    }
}

fn drop_java_arg(cfg: &mut Ini) {
    let Some(args) = cfg.get("JvmArgs") else { return };
    let kept: Vec<&str> = args.split_whitespace().filter(|a| !a.starts_with("-Dmiracle.java=")).collect();
    cfg.set("JvmArgs", &kept.join(" "));
}

// --- sharing ------------------------------------------------------------------------------------

/// Left out of a shared instance, by the path inside the instance (with `/`): this machine's
/// traces, and what the launcher makes again. `saves` too, unless asked for.
const NOT_SHARED: &[&str] = &[
    "logs",
    "crash-reports",
    "screenshots",
    "natives",
    "command_history.txt",
    "usercache.json",
    "realms_persistence.json",
    "debug-profile.json",
    "mmc-pack.json.bak",
    mmc::STATE_FILE,
];

fn shared(rel: &str, saves: bool) -> bool {
    let inside = rel.split_once('/').map(|(first, rest)| if first == "minecraft" || first == ".minecraft" { rest } else { rel });
    let names = [rel, inside.unwrap_or(rel)];
    let gone = |n: &str| NOT_SHARED.iter().any(|x| n == *x || n.starts_with(&format!("{x}/")));
    if names.iter().any(|n| gone(n)) {
        return false;
    }
    if !saves && names.iter().any(|n| *n == "saves" || n.starts_with("saves/")) {
        return false;
    }
    let file = rel.rsplit('/').next().unwrap_or(rel);
    !(file.ends_with(".jfr") || file.starts_with("hs_err_pid"))
}

/// instance.cfg as a friend should get it: no Java of this machine, no commands of its own, the
/// launcher left to choose Java.
pub fn portable_cfg(cfg: &Ini, kind: Kind) -> Ini {
    let mut cfg = cfg.clone();
    unpin_java(&mut cfg, kind);
    drop_java_arg(&mut cfg);
    if cfg.get_bool("OverrideCommands").unwrap_or(false) {
        cfg.set("OverrideCommands", "false");
    }
    for k in COMMANDS {
        cfg.remove(k);
    }
    for k in ["lastLaunchTime", "lastTimePlayed", "totalTimePlayed", "linkedInstances", "shortcuts"] {
        cfg.remove(k);
    }
    cfg
}

/// Zips the instance for someone else: its folder inside, with a portable instance.cfg and none
/// of [`NOT_SHARED`]. Prism and MultiMC import it as it is (Add Instance, Import). Returns how
/// many files went in.
pub fn share(launcher: &Launcher, instance: &Path, out: &Path, saves: bool, events: &mut dyn FnMut(Event)) -> Result<usize> {
    let folder = instance.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_else(|| "instance".into());
    if out.starts_with(instance) {
        return Err(Error(msg!("r.inside", out.display())));
    }
    events(Event::Step(msg!("r.sharing", folder, out.display())));
    let mut files = Vec::new();
    walk(instance, instance, &mut files)?;
    files.retain(|(rel, _)| shared(rel, saves));
    files.sort();
    let tmp = out.with_extension("part");
    let file = std::fs::File::create(&tmp).map_err(|e| Error::io(&tmp, e))?;
    let mut zip = zip::ZipWriter::new(std::io::BufWriter::new(file));
    let opts = zip::write::SimpleFileOptions::default().compression_method(zip::CompressionMethod::Deflated);
    let total = files.len() as u64;
    for (n, (rel, path)) in files.iter().enumerate() {
        let name = format!("{folder}/{rel}");
        let bytes = if rel == "instance.cfg" {
            portable_cfg(&mmc::instance_cfg(instance), launcher.kind).write().into_bytes()
        } else {
            fs::read(path)?
        };
        let zerr = |e: zip::result::ZipError| Error(msg!("e.io", tmp.display(), e));
        zip.start_file(name, opts).map_err(zerr)?;
        zip.write_all(&bytes).map_err(|e| Error::io(&tmp, e))?;
        events(Event::Progress(n as u64 + 1, total));
    }
    zip.finish().map_err(|e| Error(msg!("e.io", tmp.display(), e)))?.flush().map_err(|e| Error::io(&tmp, e))?;
    std::fs::rename(&tmp, out).map_err(|e| Error::io(out, e))?;
    Ok(files.len())
}

/// Puts a shared instance (a zip with `instance.cfg` in it, at its top or in one folder: ours, and
/// Prism's and MultiMC's own exports) into the launcher's `instances/`, under a folder name not
/// yet taken (" (2)" and so on). Returns the new instance's folder; check it with [`check`] next.
pub fn import(launcher: &Launcher, zip_file: &Path, events: &mut dyn FnMut(Event)) -> Result<PathBuf> {
    let file = std::fs::File::open(zip_file).map_err(|e| Error::io(zip_file, e))?;
    let bad = |e: &dyn std::fmt::Display| Error(msg!("r.badzip", zip_file.display(), e));
    let mut zip = zip::ZipArchive::new(std::io::BufReader::new(file)).map_err(|e| bad(&e))?;
    // The shallowest instance.cfg says where the instance is inside.
    let prefix = (0..zip.len())
        .filter_map(|i| zip.by_index(i).ok()?.enclosed_name())
        .filter(|p| p.file_name().is_some_and(|n| n == "instance.cfg"))
        .min_by_key(|p| p.components().count())
        .map(|p| p.parent().map(Path::to_path_buf).unwrap_or_default())
        .ok_or_else(|| bad(&"no instance.cfg"))?;
    if prefix.components().count() > 1 {
        return Err(bad(&"instance.cfg is too deep"));
    }
    let stem = zip_file.file_stem().map(|s| s.to_string_lossy().into_owned()).unwrap_or_else(|| "instance".into());
    let base = mmc::folder_name(&prefix.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or(stem));
    let instances = launcher.root.join("instances");
    let mut dir = instances.join(&base);
    let mut n = 2;
    while dir.exists() {
        dir = instances.join(format!("{base} ({n})"));
        n += 1;
    }
    events(Event::Step(msg!("r.importing", zip_file.display(), dir.display())));
    let tmp = instances.join(format!(".{base}.part"));
    let _ = std::fs::remove_dir_all(&tmp);
    let total = zip.len() as u64;
    for i in 0..zip.len() {
        let mut entry = zip.by_index(i).map_err(|e| bad(&e))?;
        let Some(path) = entry.enclosed_name() else { return Err(bad(&format!("{} leaves the folder", entry.name()))) };
        let Ok(rel) = path.strip_prefix(&prefix) else { continue };
        if rel.as_os_str().is_empty() {
            continue;
        }
        let to = tmp.join(rel);
        if entry.is_dir() {
            fs::create_dir_all(&to)?;
        } else {
            let mut bytes = Vec::with_capacity(entry.size() as usize);
            std::io::Read::read_to_end(&mut entry, &mut bytes).map_err(|e| bad(&e))?;
            fs::write(&to, &bytes)?;
        }
        events(Event::Progress(i as u64 + 1, total));
    }
    if !tmp.join("mmc-pack.json").is_file() {
        let _ = std::fs::remove_dir_all(&tmp);
        return Err(bad(&"no mmc-pack.json next to instance.cfg"));
    }
    std::fs::rename(&tmp, &dir).map_err(|e| Error::io(&dir, e))?;
    Ok(dir)
}

fn walk(root: &Path, dir: &Path, out: &mut Vec<(String, PathBuf)>) -> Result<()> {
    let rd = std::fs::read_dir(dir).map_err(|e| Error::io(dir, e))?;
    for e in rd.flatten() {
        let p = e.path();
        let rel = p.strip_prefix(root).unwrap_or(&p).to_string_lossy().replace('\\', "/");
        let Ok(t) = e.file_type() else { continue };
        if t.is_dir() {
            if shared(&rel, true) {
                walk(root, &p, out)?;
            }
        } else if t.is_file() {
            out.push((rel, p));
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::TempDir;

    fn prism(root: &Path) -> Launcher {
        Launcher { kind: Kind::Prism, root: root.to_path_buf(), flatpak: false }
    }

    const FRIEND: &str = "[General]\nAutomaticJava=true\nJavaPath=/home/someone/.var/app/x/java/bin/java\nJavaSignature=abc\n\
        JavaVersion=25.0.1\nOverrideJavaLocation=true\nOverrideCommands=true\nPreLaunchCommand=\nWrapperCommand=taskset -c 0-3\n\
        PostExitCommand=\nOverrideJavaArgs=true\nJvmArgs=-Xss4m -Dmiracle.java=../../../java/gone\nname=26.3\n\
        lastLaunchTime=1798815248042\ntotalTimePlayed=47261\n";

    fn instance(t: &TempDir) -> PathBuf {
        let dir = t.path().join("instances/26.3");
        std::fs::create_dir_all(dir.join("minecraft/mods")).unwrap();
        std::fs::write(dir.join("instance.cfg"), FRIEND).unwrap();
        std::fs::write(
            dir.join("mmc-pack.json"),
            r#"{"components":[{"uid":"net.minecraft","version":"26.3"}],"formatVersion":1}"#,
        )
        .unwrap();
        dir
    }

    #[test]
    fn programs() {
        assert_eq!(program("taskset -c 0-3").as_deref(), Some("taskset"));
        assert_eq!(program("\"C:/Program Files/x.exe\" -a").as_deref(), Some("C:/Program Files/x.exe"));
        assert_eq!(program("  "), None);
        let t = TempDir::new("repair-prog");
        std::fs::write(t.path().join("here"), "").unwrap();
        let path = std::env::join_paths([t.path()]).unwrap();
        assert!(found_program("here", &path));
        assert!(!found_program("taskset-nowhere", &path));
        assert!(found_program(&t.path().join("here").to_string_lossy(), &path));
    }

    #[test]
    fn a_friends_instance() {
        let t = TempDir::new("repair-friend");
        let dir = instance(&t);
        let l = prism(t.path());
        let cfg = mmc::instance_cfg(&dir);
        let found = check_with(&l, &dir, &cfg, &|p| p != "taskset");
        assert_eq!(
            found,
            vec![
                Problem::Command("WrapperCommand".into(), "taskset -c 0-3".into()),
                Problem::Java("/home/someone/.var/app/x/java/bin/java".into()),
                Problem::JavaArg("../../../java/gone".into()),
            ]
        );
        // A wrapper this system has is no problem.
        assert_eq!(check_with(&l, &dir, &cfg, &|_| true).len(), 2);
        // Commands the instance doesn't use aren't looked at.
        let mut off = cfg.clone();
        off.set("OverrideCommands", "false");
        assert!(!check_with(&l, &dir, &off, &|_| false).iter().any(|p| matches!(p, Problem::Command(..))));

        let mut events = |_| {};
        fix(&l, &dir, &found, &mut events).unwrap();
        let after = mmc::instance_cfg(&dir);
        assert_eq!(after.get("WrapperCommand"), None);
        assert_eq!(after.get("OverrideCommands").as_deref(), Some("false"));
        assert_eq!(after.get("OverrideJavaLocation").as_deref(), Some("false"));
        assert_eq!(after.get("JavaPath"), None);
        assert_eq!(after.get("JavaSignature"), None);
        assert_eq!(after.get("AutomaticJava").as_deref(), Some("true"));
        assert_eq!(after.get("JvmArgs").as_deref(), Some("-Xss4m"));
        assert_eq!(after.get("name").as_deref(), Some("26.3"));
        assert!(check_with(&l, &dir, &after, &|p| p != "taskset").is_empty());
    }

    #[test]
    fn another_command_stays() {
        let t = TempDir::new("repair-keep");
        let dir = instance(&t);
        let mut cfg = mmc::instance_cfg(&dir);
        cfg.set("PreLaunchCommand", "echo hi");
        std::fs::write(dir.join("instance.cfg"), cfg.write()).unwrap();
        let problems = vec![Problem::Command("WrapperCommand".into(), "taskset -c 0-3".into())];
        fix(&prism(t.path()), &dir, &problems, &mut |_| {}).unwrap();
        let after = mmc::instance_cfg(&dir);
        assert_eq!(after.get("PreLaunchCommand").as_deref(), Some("echo hi"));
        assert_eq!(after.get("OverrideCommands").as_deref(), Some("true"));
        assert_eq!(after.get("JavaPath").as_deref(), Some("/home/someone/.var/app/x/java/bin/java"));
    }

    #[test]
    fn sharing() {
        let t = TempDir::new("repair-share");
        let dir = instance(&t);
        for f in [
            "minecraft/mods/sodium.jar",
            "minecraft/config/sodium.json",
            "minecraft/.miracle/translated/x.jar",
            "minecraft/saves/World/level.dat",
            "minecraft/logs/latest.log",
            "minecraft/somnia.jfr",
            "minecraft/usercache.json",
            "minecraft/options.txt",
            "libraries/miracle-loader-1.53.1.jar",
            "patches/io.github.hronosin.miracle.json",
            ".miracle-installer.json",
            "mmc-pack.json.bak",
        ] {
            let p = dir.join(f);
            std::fs::create_dir_all(p.parent().unwrap()).unwrap();
            std::fs::write(p, f).unwrap();
        }
        let out = t.path().join("26.3.zip");
        let n = share(&prism(t.path()), &dir, &out, false, &mut |_| {}).unwrap();
        let mut zip = zip::ZipArchive::new(std::fs::File::open(&out).unwrap()).unwrap();
        let mut names: Vec<String> = zip.file_names().map(str::to_string).collect();
        names.sort();
        assert_eq!(
            names,
            [
                "26.3/instance.cfg",
                "26.3/libraries/miracle-loader-1.53.1.jar",
                "26.3/minecraft/.miracle/translated/x.jar",
                "26.3/minecraft/config/sodium.json",
                "26.3/minecraft/mods/sodium.jar",
                "26.3/minecraft/options.txt",
                "26.3/mmc-pack.json",
                "26.3/patches/io.github.hronosin.miracle.json",
            ]
        );
        assert_eq!(n, names.len());
        let mut cfg = String::new();
        std::io::Read::read_to_string(&mut zip.by_name("26.3/instance.cfg").unwrap(), &mut cfg).unwrap();
        let cfg = Ini::parse(&cfg);
        for gone in ["JavaPath", "JavaSignature", "WrapperCommand", "lastLaunchTime", "totalTimePlayed"] {
            assert_eq!(cfg.get(gone), None, "{gone}");
        }
        assert_eq!(cfg.get("OverrideCommands").as_deref(), Some("false"));
        assert_eq!(cfg.get("AutomaticJava").as_deref(), Some("true"));
        assert_eq!(cfg.get("JvmArgs").as_deref(), Some("-Xss4m"));
        assert!(!cfg.write().contains("/home/"));
        // The instance itself is as it was.
        assert_eq!(std::fs::read_to_string(dir.join("instance.cfg")).unwrap(), FRIEND);

        share(&prism(t.path()), &dir, &out, true, &mut |_| {}).unwrap();
        let zip = zip::ZipArchive::new(std::fs::File::open(&out).unwrap()).unwrap();
        assert!(zip.file_names().any(|n| n == "26.3/minecraft/saves/World/level.dat"));
        assert!(share(&prism(t.path()), &dir, &dir.join("x.zip"), false, &mut |_| {}).is_err());
    }

    #[test]
    fn importing() {
        let t = TempDir::new("repair-import");
        let dir = instance(&t);
        std::fs::write(dir.join("minecraft/mods/sodium.jar"), "sodium").unwrap();
        let out = t.path().join("26.3.zip");
        share(&prism(t.path()), &dir, &out, false, &mut |_| {}).unwrap();
        let friend = t.path().join("friend");
        let l = prism(&friend);
        let a = import(&l, &out, &mut |_| {}).unwrap();
        assert_eq!(a, friend.join("instances/26.3"));
        assert_eq!(std::fs::read_to_string(a.join("minecraft/mods/sodium.jar")).unwrap(), "sodium");
        assert!(!std::fs::read_to_string(a.join("instance.cfg")).unwrap().contains("taskset"));
        // Again: a folder of its own.
        assert_eq!(import(&l, &out, &mut |_| {}).unwrap(), friend.join("instances/26.3 (2)"));
        // Prism's own export: the instance at the zip's top.
        let flat = t.path().join("flat.zip");
        {
            let mut z = zip::ZipWriter::new(std::fs::File::create(&flat).unwrap());
            let o = zip::write::SimpleFileOptions::default();
            for (n, b) in [("instance.cfg", "name=Flat\n"), ("mmc-pack.json", "{}"), ("minecraft/options.txt", "x")] {
                z.start_file(n, o).unwrap();
                z.write_all(b.as_bytes()).unwrap();
            }
            z.finish().unwrap();
        }
        let f = import(&l, &flat, &mut |_| {}).unwrap();
        assert_eq!(f, friend.join("instances/flat"));
        assert!(f.join("minecraft/options.txt").is_file());
        // Not an instance.
        let junk = t.path().join("junk.zip");
        {
            let mut z = zip::ZipWriter::new(std::fs::File::create(&junk).unwrap());
            z.start_file("readme.txt", zip::write::SimpleFileOptions::default()).unwrap();
            z.finish().unwrap();
        }
        assert_eq!(import(&l, &junk, &mut |_| {}).unwrap_err().0.key, "r.badzip");
    }
}
