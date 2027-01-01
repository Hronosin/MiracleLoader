//! `miracle consecrate` (alias `install`): puts MiracleLoader into a Prism Launcher instance as a
//! custom component, the same way on Linux, macOS and Windows. The Java tool's Consecrate, whole,
//! in one file: finding Prism's data folder and its instances, refusing while Prism runs, the
//! component (libraries/, patches/io.github.hronosin.miracle.json, mmc-pack.json, backed up first),
//! the library and the examples into the mods folder, and taking it all out again.

use std::path::{Path, PathBuf};

use indexmap::IndexMap;
use miracle_core::env::{self, Os};
use miracle_core::error::{At, Res};
use miracle_core::json::{self, Json};
use miracle_core::targets;

use crate::{files, heresy, toolchain, VERSION};

pub const UID: &str = "io.github.hronosin.miracle";
const MAIN_CLASS: &str = "io.github.hronosin.miracle.Resurrection";
const OTHER_LOADERS: [&str; 5] = ["net.fabricmc.fabric-loader", "org.quiltmc.quilt-loader", "net.neoforged", "net.minecraftforge", "com.mumfrey.liteloader"];
/// Example mods copied along with --examples, when they sit next to the toolchain.
const EXAMPLES: [&str; 6] = ["title-mod", "dirt-diamonds", "super-jump", "sprint-jump", "jump-counter", "hallelujah"];
/// The oldest version MiracleToolChain runs on.
pub const LIBRARY_FLOOR: &str = "1.21.11";

pub fn run(mut args: Vec<String>, prism_option: Option<String>) -> Res<i32> {
    let mut take = |name: &str| match args.iter().position(|a| a == name) {
        Some(i) => {
            args.remove(i);
            true
        }
        None => false,
    };
    let list = take("--list");
    let uninstall = take("--uninstall");
    let examples = take("--examples");
    let prism = prism_data(prism_option.as_deref())?;
    if list {
        list_instances(&prism)?;
        return Ok(0);
    }
    if args.is_empty() {
        list_instances(&prism)?;
        return heresy("which instance? miracle consecrate \"Instance name\" (or --uninstall \"Instance name\")");
    }
    let instance = find_instance(&prism, &args.join(" "))?;
    let running = prism_running();
    if !running.is_empty() {
        return heresy(format!(
            "Prism Launcher is running ({}). Close it first: it rewrites mmc-pack.json on exit and would undo this.",
            running.join(", ")
        ));
    }
    if uninstall {
        uninstall_from(&instance)
    } else {
        install(&instance, examples)
    }
}

fn parse_obj(file: &Path) -> Res<IndexMap<String, Json>> {
    match json::parse(&files::read(file)?) {
        Ok(Json::Obj(m)) => Ok(m),
        Ok(_) => Err(miracle_core::error::Fail::io(format!("{}: not a JSON object", file.display()))),
        Err(e) => Err(miracle_core::error::Fail::io(e.0)),
    }
}

fn obj<const N: usize>(pairs: [(&str, Json); N]) -> Json {
    Json::object(pairs)
}

/// Prism uses either "minecraft" or ".minecraft" as the game folder.
pub fn game_dir(instance: &Path) -> PathBuf {
    if instance.join(".minecraft").is_dir() {
        instance.join(".minecraft")
    } else {
        instance.join("minecraft")
    }
}

fn install(instance: &Path, examples: bool) -> Res<i32> {
    let pack_file = instance.join("mmc-pack.json");
    let mut pack = parse_obj(&pack_file)?;
    let mut components: Vec<Json> = pack.get("components").map(|c| c.arr().to_vec()).unwrap_or_default();
    let mut mc = "?".to_string();
    for c in &components {
        let uid = c.str(&["uid"]);
        if uid.as_deref() == Some("net.minecraft") {
            mc = c.str(&["version"]).or_else(|| c.str(&["cachedVersion"])).unwrap_or_else(|| "?".into());
        }
        if let Some(u) = uid.as_deref().filter(|u| OTHER_LOADERS.contains(u)) {
            return heresy(format!("{} already has {u}. Two loaders both want to own mainClass. Use a clean vanilla instance.", name(instance)));
        }
    }
    if !mc.starts_with("26.") {
        println!("NOTE: Minecraft {mc} is obfuscated. Mods need a variant baked for exactly {mc} (miracle bake does it when {mc} is in targets).");
        println!("      MiracleLoader needs Java 25; if Prism starts this version with an older Java, it finds a Java 25 by itself and relaunches the game in it.");
    }
    let version = VERSION;
    let loader = toolchain::loader_jar()?;

    let libraries = instance.join("libraries");
    std::fs::create_dir_all(&libraries).at(&libraries)?;
    remove_old_loaders(&libraries)?;
    let lib_file = format!("miracle-loader-{version}.jar");
    files::copy(&loader, &libraries.join(&lib_file))?;

    let patches = instance.join("patches");
    std::fs::create_dir_all(&patches).at(&patches)?;
    let patch = obj([
        ("formatVersion", Json::Long(1)),
        ("uid", Json::str_(UID)),
        ("name", Json::str_("MiracleLoader")),
        ("version", Json::str_(version)),
        ("mainClass", Json::str_(MAIN_CLASS)),
        ("libraries", Json::Arr(vec![obj([("name", Json::str_(format!("io.github.hronosin:miracle-loader:{version}"))), ("MMC-hint", Json::str_("local"))])])),
        ("requires", Json::Arr(vec![obj([("uid", Json::str_("net.minecraft"))])])),
        ("order", Json::Long(10)),
    ]);
    let patch_file = patches.join(format!("{UID}.json"));
    files::write(&patch_file, &json::write(&patch))?;

    let backup = instance.join("mmc-pack.json.bak");
    files::copy(&pack_file, &backup)?;
    components.retain(|c| c.str(&["uid"]).as_deref() != Some(UID));
    components.push(obj([
        ("uid", Json::str_(UID)),
        ("cachedName", Json::str_("MiracleLoader")),
        ("cachedVersion", Json::str_(version)),
        ("cachedRequires", Json::Arr(vec![obj([("uid", Json::str_("net.minecraft"))])])),
    ]));
    pack.insert("components".into(), Json::Arr(components));
    files::write(&pack_file, &json::write(&Json::Obj(pack)))?;

    let mods = game_dir(instance).join("mods");
    std::fs::create_dir_all(&mods).at(&mods)?;
    let mut copied = Vec::new();
    let numeric = !mc.is_empty() && mc.split('.').count() >= 2 && mc.split('.').all(|p| !p.is_empty() && p.bytes().all(|b| b.is_ascii_digit()));
    let old = numeric && targets::compare(&mc, LIBRARY_FLOOR) == std::cmp::Ordering::Less;
    if old {
        println!("NOTE: MiracleToolChain and the example mods run on {LIBRARY_FLOOR} and 26.x only, so none were copied. A mod for {mc} is plain RGCT, baked for {mc}.");
        if mods.join("miracle-toolchain.jar").exists() {
            println!("      {} is there from before: it won't load on {mc}, take it out.", mods.join("miracle-toolchain.jar").display());
        }
    }
    if !old {
        match toolchain::toolchain_jar() {
            Ok(lib) => {
                files::copy(&lib, &mods.join("miracle-toolchain.jar"))?;
                copied.push("miracle-toolchain.jar".to_string());
            }
            Err(miracle_core::error::Fail::Heresy(_)) => println!(
                "NOTE: no MiracleToolChain library next to the toolchain, so none was copied; mods that depend on miracle-toolchain need it in {}.",
                mods.display()
            ),
            Err(e) => return Err(e),
        }
    }
    if examples && !old {
        for e in EXAMPLES {
            let jar = loader.with_file_name(format!("{e}.jar"));
            if jar.is_file() {
                files::copy(&jar, &mods.join(format!("{e}.jar")))?;
                copied.push(format!("{e}.jar"));
            }
        }
    }
    println!("MiracleLoader {version} consecrated in \"{}\" (Minecraft {mc}).", name(instance));
    println!("  loader : {}", libraries.join(&lib_file).display());
    println!("  patch  : {}", patch_file.display());
    println!("  mods   : {}{}", mods.display(), if copied.is_empty() { String::new() } else { format!("   ({})", copied.join(", ")) });
    println!("  backup : {}", backup.display());
    println!();
    println!("Now open Prism, launch the instance and watch the log for [Miracle] lines. Amen.");
    Ok(0)
}

fn uninstall_from(instance: &Path) -> Res<i32> {
    let pack_file = instance.join("mmc-pack.json");
    let mut pack = parse_obj(&pack_file)?;
    let mut components: Vec<Json> = pack.get("components").map(|c| c.arr().to_vec()).unwrap_or_default();
    let before = components.len();
    components.retain(|c| c.str(&["uid"]).as_deref() != Some(UID));
    let had = components.len() != before;
    pack.insert("components".into(), Json::Arr(components));
    files::write(&pack_file, &json::write(&Json::Obj(pack)))?;
    let patch = instance.join("patches").join(format!("{UID}.json"));
    if patch.exists() {
        std::fs::remove_file(&patch).at(&patch)?;
    }
    remove_old_loaders(&instance.join("libraries"))?;
    if had {
        println!("MiracleLoader removed from \"{}\". Mods in the mods folder were left alone.", name(instance));
    } else {
        println!("\"{}\" had no MiracleLoader; its leftovers, if any, are gone.", name(instance));
    }
    Ok(0)
}

fn remove_old_loaders(libraries: &Path) -> Res<()> {
    if !libraries.is_dir() {
        return Ok(());
    }
    for p in files::list(libraries)? {
        let n = files::name(&p);
        if n.starts_with("miracle-loader-") && n.ends_with(".jar") {
            std::fs::remove_file(&p).at(&p)?;
        }
    }
    Ok(())
}

// --- finding Prism ----------------------------------------------------------------------

/// Prism Launcher's data folder: --prism, PRISM_DATA, or where Prism keeps it on this OS.
pub fn prism_data(option: Option<&str>) -> Res<PathBuf> {
    let explicit = option.map(String::from).or_else(|| env::var("PRISM_DATA"));
    if let Some(e) = explicit.filter(|e| !e.is_empty()) {
        let p = PathBuf::from(&e);
        if !p.join("instances").is_dir() {
            return heresy(format!("no Prism Launcher data at {} (it should have an instances folder)", p.display()));
        }
        return Ok(p);
    }
    let cands = candidates(Os::current(), &env::real_env);
    for c in &cands {
        if c.join("instances").is_dir() {
            return Ok(c.clone());
        }
    }
    let mut sb = String::from("Prism Launcher's data folder wasn't found. Looked in:");
    for c in &cands {
        sb.push_str(&format!("\n    {}", c.display()));
    }
    sb.push_str("\n  Portable or elsewhere? Pass --prism \"folder\" or set PRISM_DATA (Prism shows it: Folders > Launcher Root).");
    heresy(sb)
}

/// Where Prism keeps its data: Flatpak or native on Linux, %APPDATA% (or scoop) on Windows,
/// Application Support on macOS.
pub fn candidates(os: Os, e: env::Env) -> Vec<PathBuf> {
    let home = env::user_home_in(os, e);
    match os {
        Os::Windows => vec![
            match e("APPDATA") {
                Some(a) => PathBuf::from(a).join("PrismLauncher"),
                None => home.join("AppData").join("Roaming").join("PrismLauncher"),
            },
            home.join("scoop").join("persist").join("prismlauncher"),
        ],
        Os::Mac => vec![home.join("Library").join("Application Support").join("PrismLauncher")],
        Os::Linux => vec![
            home.join(".var").join("app").join("org.prismlauncher.PrismLauncher").join("data").join("PrismLauncher"),
            match e("XDG_DATA_HOME").filter(|x| !x.is_empty()) {
                Some(x) => PathBuf::from(x).join("PrismLauncher"),
                None => home.join(".local").join("share").join("PrismLauncher"),
            },
        ],
    }
}

/// By folder name, or by the name Prism shows (instance.cfg's name=), ignoring case.
pub fn find_instance(prism: &Path, name_: &str) -> Res<PathBuf> {
    let by_folder = prism.join("instances").join(name_);
    if by_folder.join("mmc-pack.json").is_file() {
        return Ok(by_folder);
    }
    let matches: Vec<PathBuf> = instances(prism)?
        .into_iter()
        .filter(|i| eq_ignore_case(&name(i), name_) || eq_ignore_case(&display_name(i), name_))
        .collect();
    if matches.len() == 1 {
        return Ok(matches[0].clone());
    }
    list_instances(prism)?;
    if matches.is_empty() {
        heresy(format!("no instance called \"{name_}\""))
    } else {
        heresy(format!("\"{name_}\" is the name of {} instances; use the folder name", matches.len()))
    }
}

/// `String.equalsIgnoreCase`: char by char, upper then lower case.
fn eq_ignore_case(a: &str, b: &str) -> bool {
    let (x, y): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    x.len() == y.len()
        && x.iter().zip(&y).all(|(p, q)| {
            p == q || p.to_uppercase().eq(q.to_uppercase()) || p.to_lowercase().eq(q.to_lowercase())
        })
}

pub fn instances(prism: &Path) -> Res<Vec<PathBuf>> {
    let dir = prism.join("instances");
    let mut out: Vec<PathBuf> = std::fs::read_dir(&dir).at(&dir)?.flatten().map(|e| e.path()).filter(|p| p.join("mmc-pack.json").is_file()).collect();
    out.sort();
    Ok(out)
}

pub fn list_instances(prism: &Path) -> Res<()> {
    println!("Instances in {}:", prism.join("instances").display());
    for i in instances(prism)? {
        let shown = display_name(&i);
        let ours = i.join("patches").join(format!("{UID}.json")).is_file();
        println!(
            "  {}{}{}",
            name(&i),
            if shown.is_empty() || shown == name(&i) { String::new() } else { format!("   (\"{shown}\")") },
            if ours { "   [consecrated]" } else { "" }
        );
    }
    Ok(())
}

fn display_name(instance: &Path) -> String {
    let Ok(text) = std::fs::read_to_string(instance.join("instance.cfg")) else { return String::new() };
    for line in text.lines() {
        if let Some(n) = line.strip_prefix("name=") {
            return miracle_core::jstr::strip(n).to_string();
        }
    }
    String::new()
}

fn name(instance: &Path) -> String {
    files::name(instance)
}

// --- is Prism running? ------------------------------------------------------------------

/// The program names that mean Prism is up: its own, and `prismrun` (the Flatpak's). MIRACLE_PRISM_PROCESSES
/// (comma-separated) replaces the list.
pub fn prism_process_names() -> Vec<String> {
    let list = env::var("MIRACLE_PRISM_PROCESSES").unwrap_or_else(|| "prismlauncher,prismrun".into());
    list.split(',').filter(|n| !miracle_core::jstr::is_blank(n)).map(|n| miracle_core::jstr::strip(n).to_lowercase()).collect()
}

/// Prism's processes, on any OS: "name pid" each, none when it's closed.
pub fn prism_running() -> Vec<String> {
    let me = std::process::id();
    let names = prism_process_names();
    processes()
        .into_iter()
        .filter(|p| p.pid != me && is_prism(p.command.as_deref(), &p.arguments, &names))
        .map(|p| format!("{} {}", p.command.as_deref().map(base_name).unwrap_or_else(|| "?".into()), p.pid))
        .collect()
}

pub struct Proc {
    pub pid: u32,
    pub command: Option<String>,
    pub arguments: Vec<String>,
}

pub fn is_prism(command: Option<&str>, arguments: &[String], names: &[String]) -> bool {
    let cmd = command.map(base_name).unwrap_or_default();
    if starts_with_any(&cmd, names) {
        return true;
    }
    // Flatpak's bwrap: "bwrap --args 75 -- prismlauncher"
    if cmd == "bwrap" || cmd == "flatpak" {
        return arguments.iter().any(|a| starts_with_any(&base_name(a), names));
    }
    false
}

fn starts_with_any(s: &str, names: &[String]) -> bool {
    !s.is_empty() && names.iter().any(|n| s.starts_with(n.as_str()))
}

/// The last part of a path, on any OS's separators, lower-cased, without Windows' .exe.
pub fn base_name(path: &str) -> String {
    let b = path[path.rfind(['/', '\\']).map(|i| i + 1).unwrap_or(0)..].to_lowercase();
    b.strip_suffix(".exe").map(String::from).unwrap_or(b)
}

#[cfg(target_os = "linux")]
fn processes() -> Vec<Proc> {
    let mut out = Vec::new();
    let Ok(rd) = std::fs::read_dir("/proc") else { return out };
    for e in rd.flatten() {
        let Ok(pid) = e.file_name().to_string_lossy().parse::<u32>() else { continue };
        let dir = e.path();
        let cmdline: Vec<String> = std::fs::read(dir.join("cmdline"))
            .map(|b| b.split(|c| *c == 0).filter(|a| !a.is_empty()).map(|a| String::from_utf8_lossy(a).into_owned()).collect())
            .unwrap_or_default();
        let command = std::fs::read_link(dir.join("exe")).ok().map(|p| {
            let s = p.display().to_string();
            s.strip_suffix(" (deleted)").map(String::from).unwrap_or(s)
        });
        let command = command.or_else(|| cmdline.first().cloned());
        if command.is_none() {
            continue;
        }
        out.push(Proc { pid, command, arguments: cmdline.into_iter().skip(1).collect() });
    }
    out
}

#[cfg(windows)]
fn processes() -> Vec<Proc> {
    use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::System::Diagnostics::ToolHelp::{CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS};
    let mut out = Vec::new();
    unsafe {
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if snap == INVALID_HANDLE_VALUE {
            return out;
        }
        let mut e: PROCESSENTRY32W = std::mem::zeroed();
        e.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;
        let mut ok = Process32FirstW(snap, &mut e);
        while ok != 0 {
            let len = e.szExeFile.iter().position(|c| *c == 0).unwrap_or(e.szExeFile.len());
            let name = String::from_utf16_lossy(&e.szExeFile[..len]);
            out.push(Proc { pid: e.th32ProcessID, command: Some(name), arguments: vec![] });
            ok = Process32NextW(snap, &mut e);
        }
        CloseHandle(snap);
    }
    out
}

#[cfg(all(unix, not(target_os = "linux")))]
fn processes() -> Vec<Proc> {
    let Ok(out) = std::process::Command::new("ps").args(["-axo", "pid=,comm="]).output() else { return vec![] };
    String::from_utf8_lossy(&out.stdout)
        .lines()
        .filter_map(|l| {
            let l = l.trim();
            let (pid, comm) = l.split_once(char::is_whitespace)?;
            Some(Proc { pid: pid.parse().ok()?, command: Some(comm.trim().to_string()), arguments: vec![] })
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    #[test]
    fn base_names_any_os() {
        assert_eq!(base_name("C:\\Program Files\\PrismLauncher\\prismlauncher.exe"), "prismlauncher");
        assert_eq!(base_name("/usr/bin/PrismLauncher"), "prismlauncher");
        assert_eq!(base_name("prismrun"), "prismrun");
    }

    #[test]
    fn prism_is_seen() {
        let names = vec!["prismlauncher".to_string(), "prismrun".to_string()];
        assert!(is_prism(Some("C:\\Apps\\PrismLauncher.exe"), &[], &names));
        assert!(is_prism(Some("/usr/bin/bwrap"), &["--args".into(), "75".into(), "--".into(), "/app/bin/prismlauncher".into()], &names));
        assert!(!is_prism(Some("/usr/bin/bwrap"), &["steam".into()], &names));
        assert!(!is_prism(Some("/usr/bin/sleep"), &[], &names));
        assert!(!is_prism(None, &[], &names));
    }

    #[test]
    fn candidates_per_os() {
        let m: HashMap<&str, String> = HashMap::from([
            ("APPDATA", "C:\\Users\\Ann\\AppData\\Roaming".to_string()),
            ("USERPROFILE", "C:\\Users\\Ann".to_string()),
            ("HOME", "/home/ann".to_string()),
        ]);
        let e = move |k: &str| m.get(k).cloned();
        let w = candidates(Os::Windows, &e);
        assert_eq!(w[0], PathBuf::from("C:\\Users\\Ann\\AppData\\Roaming").join("PrismLauncher"));
        assert_eq!(w[1], PathBuf::from("C:\\Users\\Ann").join("scoop").join("persist").join("prismlauncher"));
        let l = candidates(Os::Linux, &e);
        assert_eq!(l[1], PathBuf::from("/home/ann/.local/share/PrismLauncher"));
        assert_eq!(candidates(Os::Mac, &e)[0], PathBuf::from("/home/ann/Library/Application Support/PrismLauncher"));
    }

    #[test]
    fn names_ignore_case() {
        assert!(eq_ignore_case("Pure Twenty-Six", "pure twenty-six"));
        assert!(!eq_ignore_case("Pure", "Pure 26"));
    }
}
