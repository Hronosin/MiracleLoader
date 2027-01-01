//! Prism Launcher and MultiMC: the same instance format (mmc-pack.json, patches/, libraries/,
//! instance.cfg). Installing writes exactly what `miracle consecrate` writes; the installer's extras
//! (the Java setting, Event Horizon, the Fabric bridge) come on top.

use crate::detect::Kind;
use crate::error::{fs, Error, Result};
use crate::ini::Ini;
use crate::payload::{Extras, Payload, MOD_FILES};
use crate::{json, msg, versions, Event};
use serde_json::{json, Map, Value};
use std::path::{Path, PathBuf};

pub const UID: &str = "io.github.hronosin.miracle";
pub const MAIN_CLASS: &str = "io.github.hronosin.miracle.Resurrection";
pub const OTHER_LOADERS: &[&str] =
    &["net.fabricmc.fabric-loader", "org.quiltmc.quilt-loader", "net.neoforged", "net.minecraftforge", "com.mumfrey.liteloader"];
/// What the installer changed beyond `consecrate`'s files, so uninstalling can put it back.
pub const STATE_FILE: &str = ".miracle-installer.json";

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Instance {
    pub dir: PathBuf,
    /// The folder's name.
    pub folder: String,
    /// The name the launcher shows (instance.cfg's name=), else the folder's.
    pub name: String,
    /// Minecraft's version, from the pack.
    pub minecraft: Option<String>,
    /// MiracleLoader's version, when installed.
    pub miracle: Option<String>,
    /// Another loader's component, which rules MiracleLoader out.
    pub other_loader: Option<String>,
}

pub fn read_instance(dir: &Path) -> Result<Instance> {
    let pack = fs::read_json(&dir.join("mmc-pack.json"))?;
    let mut minecraft = None;
    let mut other_loader = None;
    for c in components(&pack) {
        let uid = c.get("uid").and_then(Value::as_str).unwrap_or("");
        if uid == "net.minecraft" {
            minecraft = str_of(c, "version").or_else(|| str_of(c, "cachedVersion"));
        }
        if OTHER_LOADERS.contains(&uid) && other_loader.is_none() {
            other_loader = Some(str_of(c, "cachedName").unwrap_or_else(|| uid.to_string()));
        }
    }
    let patch = dir.join("patches").join(format!("{UID}.json"));
    let miracle =
        patch.is_file().then(|| fs::read_json(&patch).ok().and_then(|p| str_of(&p, "version")).unwrap_or_else(|| "?".into()));
    let folder = dir.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    let name = display_name(dir).filter(|n| !n.is_empty()).unwrap_or_else(|| folder.clone());
    Ok(Instance { dir: dir.to_path_buf(), folder, name, minecraft, miracle, other_loader })
}

fn str_of(v: &Value, k: &str) -> Option<String> {
    v.get(k).and_then(Value::as_str).map(str::to_string)
}

fn components(pack: &Value) -> Vec<&Value> {
    pack.get("components").and_then(Value::as_array).map(|a| a.iter().collect()).unwrap_or_default()
}

fn display_name(dir: &Path) -> Option<String> {
    let text = std::fs::read_to_string(dir.join("instance.cfg")).ok()?;
    Ini::parse(&text).get("name")
}

/// The instances of a launcher's data folder, sorted by folder.
pub fn instances(root: &Path) -> Vec<Instance> {
    let mut dirs: Vec<PathBuf> = std::fs::read_dir(root.join("instances"))
        .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.join("mmc-pack.json").is_file()).collect())
        .unwrap_or_default();
    dirs.sort();
    dirs.iter().filter_map(|d| read_instance(d).ok()).collect()
}

/// By folder, or by the name the launcher shows, ignoring case (as `consecrate` finds it).
pub fn find_instance(root: &Path, name: &str) -> Result<PathBuf> {
    let all = instances(root);
    // The folder as spelled on disk first (a case-insensitive file system would take any spelling).
    if let Some(i) = all.iter().find(|i| i.folder == name) {
        return Ok(i.dir.clone());
    }
    let lower = name.to_lowercase();
    let matches: Vec<&Instance> =
        all.iter().filter(|i| i.folder.to_lowercase() == lower || i.name.to_lowercase() == lower).collect();
    match matches.len() {
        1 => Ok(matches[0].dir.clone()),
        0 => Err(Error(msg!("e.noinstance", name))),
        n => Err(Error(msg!("e.ambiguous", name, n))),
    }
}

/// A folder name from a shown name: what Windows forbids replaced, no trailing dots or spaces.
pub fn folder_name(name: &str) -> String {
    let s: String = name.chars().map(|c| if "<>:\"/\\|?*".contains(c) || c.is_control() { '_' } else { c }).collect();
    let s = s.trim().trim_end_matches(['.', ' ']).to_string();
    const RESERVED: &[&str] = &["CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "LPT1", "LPT2", "LPT3"];
    if s.is_empty() || RESERVED.contains(&s.to_uppercase().as_str()) {
        format!("_{s}")
    } else {
        s
    }
}

/// A new vanilla instance: instance.cfg and an mmc-pack.json with Minecraft only (the launcher
/// adds LWJGL and the rest when it loads it). The folder gets " (2)" and so on when taken.
pub fn create_instance(root: &Path, kind: Kind, name: &str, minecraft: &str, automatic_java: bool) -> Result<PathBuf> {
    let name = name.trim();
    if name.is_empty() {
        return Err(Error(msg!("e.badname")));
    }
    let base = folder_name(name);
    let mut dir = root.join("instances").join(&base);
    let mut n = 2;
    while dir.exists() {
        dir = root.join("instances").join(format!("{base} ({n})"));
        n += 1;
    }
    let mut cfg = String::new();
    if kind == Kind::Prism {
        cfg.push_str("[General]\n");
        if automatic_java {
            cfg.push_str("AutomaticJava=true\n");
        }
    }
    cfg.push_str(&format!("InstanceType=OneSix\niconKey=default\nname={name}\n"));
    fs::write(&dir.join("instance.cfg"), cfg)?;
    let pack = json!({
        "components": [{"important": true, "uid": "net.minecraft", "version": minecraft}],
        "formatVersion": 1
    });
    fs::write(&dir.join("mmc-pack.json"), json::write(&pack))?;
    fs::create_dir_all(&dir.join(".minecraft"))?;
    Ok(dir)
}

/// The game folder: Prism and MultiMC use either `.minecraft` or `minecraft`.
pub fn game_dir(instance: &Path) -> PathBuf {
    if instance.join(".minecraft").is_dir() {
        instance.join(".minecraft")
    } else {
        instance.join("minecraft")
    }
}

/// Installs the loader: `consecrate`'s files, then the mods picked. Fails on another loader.
pub fn install(instance: &Path, payload: &Payload, extras: Extras, events: &mut dyn FnMut(Event)) -> Result<()> {
    let name = instance.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    let pack_file = instance.join("mmc-pack.json");
    let mut pack = fs::read_json(&pack_file)?;
    let info = read_instance(instance)?;
    if let Some(other) = components(&pack).iter().find_map(|c| {
        let uid = c.get("uid").and_then(Value::as_str)?;
        OTHER_LOADERS.contains(&uid).then(|| uid.to_string())
    }) {
        return Err(Error(msg!("e.loader", name, other)));
    }
    let mc = info.minecraft.clone().unwrap_or_else(|| "?".into());
    if !mc.starts_with("26.") {
        events(Event::Note(msg!("s.obf", mc)));
    }
    let version = &payload.version;

    let libraries = instance.join("libraries");
    fs::create_dir_all(&libraries)?;
    remove_old_loaders(&libraries)?;
    let lib_file = libraries.join(format!("miracle-loader-{version}.jar"));
    events(Event::Step(msg!("s.loader", lib_file.display())));
    fs::write(&lib_file, &payload.loader)?;

    events(Event::Step(msg!("s.component")));
    let patch = json!({
        "formatVersion": 1,
        "uid": UID,
        "name": "MiracleLoader",
        "version": version,
        "mainClass": MAIN_CLASS,
        "libraries": [{"name": format!("io.github.hronosin:miracle-loader:{version}"), "MMC-hint": "local"}],
        "requires": [{"uid": "net.minecraft"}],
        "order": 10
    });
    fs::write(&instance.join("patches").join(format!("{UID}.json")), json::write(&patch))?;

    fs::copy(&pack_file, &instance.join("mmc-pack.json.bak"))?;
    let comps = pack.get_mut("components").and_then(Value::as_array_mut);
    let mut list: Vec<Value> = comps.map(std::mem::take).unwrap_or_default();
    list.retain(|c| c.get("uid").and_then(Value::as_str) != Some(UID));
    list.push(json!({
        "uid": UID,
        "cachedName": "MiracleLoader",
        "cachedVersion": version,
        "cachedRequires": [{"uid": "net.minecraft"}]
    }));
    if let Value::Object(m) = &mut pack {
        m.insert("components".into(), Value::Array(list));
    }
    fs::write(&pack_file, json::write(&pack))?;

    let mods = game_dir(instance).join("mods");
    fs::create_dir_all(&mods)?;
    let (copy, skipped) = payload.mods_for(extras, &mc);
    if versions::below_library_floor(&mc) && !skipped.is_empty() {
        events(Event::Note(msg!("s.old", mc, versions::LIBRARY_FLOOR)));
    } else {
        for (file, floor) in skipped {
            events(Event::Note(msg!("s.skip", file, floor, mc)));
        }
    }
    for (file, bytes) in copy {
        events(Event::Step(msg!("s.mod", file)));
        fs::write(&mods.join(file), bytes)?;
    }
    Ok(())
}

fn remove_old_loaders(libraries: &Path) -> Result<()> {
    let Ok(rd) = std::fs::read_dir(libraries) else { return Ok(()) };
    for e in rd.flatten() {
        let n = e.file_name().to_string_lossy().into_owned();
        if n.starts_with("miracle-loader-") && n.ends_with(".jar") {
            fs::remove_file_if_exists(&e.path())?;
        }
    }
    Ok(())
}

/// Removes the component, the patch and the loader jar (as `consecrate --uninstall`), the mods the
/// installer put in that are still as it put them, and puts instance.cfg's Java settings back.
/// True when MiracleLoader was there.
pub fn uninstall(instance: &Path, payload: &Payload, events: &mut dyn FnMut(Event)) -> Result<bool> {
    let pack_file = instance.join("mmc-pack.json");
    let mut pack = fs::read_json(&pack_file)?;
    let mut had = false;
    if let Some(list) = pack.get_mut("components").and_then(Value::as_array_mut) {
        let before = list.len();
        list.retain(|c| c.get("uid").and_then(Value::as_str) != Some(UID));
        had = list.len() != before;
    }
    events(Event::Step(msg!("s.remove", "MiracleLoader")));
    fs::write(&pack_file, json::write(&pack))?;
    fs::remove_file_if_exists(&instance.join("patches").join(format!("{UID}.json")))?;
    remove_old_loaders(&instance.join("libraries"))?;
    for d in ["patches", "libraries"] {
        let _ = std::fs::remove_dir(instance.join(d)); // only when empty
    }
    let mods = game_dir(instance).join("mods");
    for file in MOD_FILES {
        let p = mods.join(file);
        let ours = [&payload.toolchain, &payload.horizon, &payload.opwgb, &payload.embroidery]
            .iter()
            .filter_map(|b| b.as_deref())
            .any(|b| std::fs::read(&p).is_ok_and(|have| have == b));
        if ours {
            events(Event::Step(msg!("s.remove", p.display())));
            fs::remove_file_if_exists(&p)?;
        }
    }
    restore_settings(instance, events)?;
    Ok(had)
}

// --- instance.cfg: Java ------------------------------------------------------------------------

/// The launcher's own settings file (its global Java settings).
pub fn global_cfg(root: &Path, kind: Kind) -> Ini {
    let name = if kind == Kind::MultiMC { "multimc.cfg" } else { "prismlauncher.cfg" };
    Ini::parse(&std::fs::read_to_string(root.join(name)).unwrap_or_default())
}

pub fn instance_cfg(instance: &Path) -> Ini {
    Ini::parse(&std::fs::read_to_string(instance.join("instance.cfg")).unwrap_or_default())
}

/// The Java the instance is set to, when it overrides the launcher's.
pub fn instance_java(instance: &Path) -> Option<PathBuf> {
    let cfg = instance_cfg(instance);
    let overrides = cfg.get_bool("OverrideJavaLocation").unwrap_or(false) || cfg.get_bool("OverrideJava").unwrap_or(false);
    overrides.then(|| cfg.get("JavaPath")).flatten().filter(|p| !p.is_empty()).map(PathBuf::from)
}

/// Prism fetches Mojang's Java for the version by itself: the instance asks for it, and the launcher allows it.
pub fn prism_fetches_java(root: &Path, instance: &Path) -> bool {
    let global = global_cfg(root, Kind::Prism);
    instance_cfg(instance).get_bool("AutomaticJava").unwrap_or(false)
        && global.get_bool("AutomaticJavaSwitch").unwrap_or(false)
        && global.get_bool("AutomaticJavaDownload").unwrap_or(false)
}

/// Settings the launcher keeps about the Java it last checked: stale once the path changes.
pub const JAVA_PROBE_KEYS: &[&str] = &["JavaSignature", "JavaVersion", "JavaArchitecture", "JavaRealArchitecture", "JavaVendor"];

/// Points the instance at this Java (the program to run), remembering what it was.
pub fn set_java_path(instance: &Path, kind: Kind, binary: &str) -> Result<()> {
    let mut changes: Vec<(&str, Option<String>)> =
        vec![("OverrideJavaLocation", Some("true".into())), ("JavaPath", Some(binary.to_string()))];
    if kind == Kind::Prism {
        changes.push(("AutomaticJava", Some("false".into())));
    }
    for k in JAVA_PROBE_KEYS {
        changes.push((k, None));
    }
    change_settings(instance, &changes)
}

/// Adds `-Dmiracle.java=<java home>` to the instance's JVM arguments, for `Resurrection` on a
/// version whose own Java is older than 25 (the launcher starts it on that one).
pub fn set_java_property(instance: &Path, global: &Ini, home: &str) -> Result<()> {
    let cfg = instance_cfg(instance);
    let current = if cfg.get_bool("OverrideJavaArgs").unwrap_or(false) {
        cfg.get("JvmArgs").unwrap_or_default()
    } else {
        global.get("JvmArgs").unwrap_or_default()
    };
    let mut args: Vec<&str> = current.split_whitespace().filter(|a| !a.starts_with("-Dmiracle.java=")).collect();
    let prop = format!("-Dmiracle.java={home}");
    args.push(&prop);
    change_settings(instance, &[("OverrideJavaArgs", Some("true".into())), ("JvmArgs", Some(args.join(" ")))])
}

/// Sets (Some) or removes (None) instance.cfg's keys, recording each key's first value in the state file.
fn change_settings(instance: &Path, changes: &[(&str, Option<String>)]) -> Result<()> {
    let cfg_file = instance.join("instance.cfg");
    let mut cfg = instance_cfg(instance);
    let state_file = instance.join(STATE_FILE);
    let mut state = if state_file.is_file() { fs::read_json(&state_file)? } else { json!({}) };
    if !state.get("instance.cfg").is_some_and(Value::is_object) {
        state["instance.cfg"] = Value::Object(Map::new());
    }
    if state.get("original").is_none() {
        state["original"] = Value::String(std::fs::read_to_string(&cfg_file).unwrap_or_default());
    }
    let saved = state["instance.cfg"].as_object_mut().unwrap();
    for (k, v) in changes {
        let old = cfg.get_raw(k);
        if !saved.contains_key(*k) {
            saved.insert(k.to_string(), old.map(Value::String).unwrap_or(Value::Null));
        }
        match v {
            Some(v) => cfg.set(k, v),
            None => cfg.remove(k),
        }
    }
    let written = cfg.write();
    fs::write(&cfg_file, &written)?;
    state["written"] = Value::String(written);
    fs::write(&state_file, json::write(&state))?;
    Ok(())
}

fn restore_settings(instance: &Path, events: &mut dyn FnMut(Event)) -> Result<()> {
    let state_file = instance.join(STATE_FILE);
    if !state_file.is_file() {
        return Ok(());
    }
    let state = fs::read_json(&state_file)?;
    let cfg_file = instance.join("instance.cfg");
    events(Event::Step(msg!("s.restore", cfg_file.display())));
    let now = std::fs::read_to_string(&cfg_file).unwrap_or_default();
    if let (Some(written), Some(original)) =
        (state.get("written").and_then(Value::as_str), state.get("original").and_then(Value::as_str))
    {
        if now == written {
            // Untouched since: back exactly as it was.
            fs::write(&cfg_file, original)?;
            fs::remove_file_if_exists(&state_file)?;
            return Ok(());
        }
    }
    let mut cfg = Ini::parse(&now);
    if let Some(saved) = state.get("instance.cfg").and_then(Value::as_object) {
        for (k, v) in saved {
            match v.as_str() {
                Some(v) => cfg.set_raw(k, v),
                None => cfg.remove(k),
            }
        }
    }
    fs::write(&cfg_file, cfg.write())?;
    fs::remove_file_if_exists(&state_file)?;
    Ok(())
}
