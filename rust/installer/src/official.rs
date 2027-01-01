//! The official Minecraft Launcher's .minecraft, the way Fabric's installer uses it: a version in
//! `versions/<id>/<id>.json` that inherits the vanilla one and swaps the main class, the loader as
//! a library under `libraries/`, and a profile in `launcher_profiles.json`. Launchers that read
//! .minecraft/versions (TLauncher and the like) see the version too.

use crate::error::{fs, Error, Result};
use crate::payload::{Extras, Payload, MOD_FILES};
use crate::{json, msg, versions, Event};
use serde_json::{json, Map, Value};
use sha1::{Digest, Sha1};
use std::path::{Path, PathBuf};

pub const MAIN_CLASS: &str = crate::mmc::MAIN_CLASS;
pub const PREFIX: &str = "miracleloader-";
const ICON: &[u8] = include_bytes!("../../../docs/icon.png");

/// `miracleloader-1.53.0-26.4.1`, as Fabric names its `fabric-loader-0.16.0-1.21`.
pub fn version_id(loader: &str, minecraft: &str) -> String {
    format!("{PREFIX}{loader}-{minecraft}")
}

/// The profile's key in launcher_profiles.json: one per Minecraft version, kept across updates.
pub fn profile_key(minecraft: &str) -> String {
    format!("{PREFIX}{minecraft}")
}

pub fn profile_name(minecraft: &str) -> String {
    format!("MiracleLoader {minecraft}")
}

/// The profile's own game folder, so its mods don't mix with another loader's.
pub fn game_dir(mc_dir: &Path, minecraft: &str) -> PathBuf {
    mc_dir.join("miracleloader").join(minecraft)
}

pub fn library_path(loader: &str) -> String {
    format!("io/github/hronosin/miracle-loader/{loader}/miracle-loader-{loader}.jar")
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// The version JSON. `time` is ISO-8601 (the launcher sorts versions by it).
pub fn version_json(payload: &Payload, minecraft: &str, time: &str) -> Value {
    let loader = &payload.version;
    let mut v = json!({
        "id": version_id(loader, minecraft),
        "inheritsFrom": minecraft,
        "releaseTime": time,
        "time": time,
        "type": "release",
        "mainClass": MAIN_CLASS,
        "arguments": {"game": [], "jvm": []},
        "libraries": [{
            "name": format!("io.github.hronosin:miracle-loader:{loader}"),
            "downloads": {"artifact": {
                "path": library_path(loader),
                "sha1": hex(&Sha1::digest(&payload.loader)),
                "size": payload.loader.len(),
                // Empty: the launcher checks the file it has against sha1 and never downloads it.
                "url": ""
            }}
        }]
    });
    if versions::game_java(minecraft) < crate::java::NEEDED {
        // The launcher's own Java 25 (26.x's runtime) instead of the version's older one.
        v["javaVersion"] = json!({"component": "java-runtime-epsilon", "majorVersion": 25});
    }
    v
}

pub fn now_iso() -> String {
    // Seconds since 1970 to a UTC date, without a date library.
    let secs = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
    let (days, rem) = (secs / 86400, secs % 86400);
    let (h, m, s) = (rem / 3600, rem % 3600 / 60, rem % 60);
    // Civil from days (Howard Hinnant's algorithm).
    let z = days as i64 + 719468;
    let era = z.div_euclid(146097);
    let doe = z - era * 146097;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let mo = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = if mo <= 2 { y + 1 } else { y };
    format!("{y:04}-{mo:02}-{d:02}T{h:02}:{m:02}:{s:02}.000Z")
}

/// Installs for one Minecraft version; returns the profile's name.
pub fn install(
    mc_dir: &Path,
    minecraft: &str,
    payload: &Payload,
    extras: Extras,
    time: &str,
    events: &mut dyn FnMut(Event),
) -> Result<String> {
    if !mc_dir.join("launcher_profiles.json").is_file() && !mc_dir.join("versions").is_dir() {
        return Err(Error(msg!("e.noprofiles", mc_dir.display())));
    }
    let loader = &payload.version;
    let id = version_id(loader, minecraft);

    // by components, so the path printed on Windows has one kind of slash
    let lib = library_path(loader).split('/').fold(mc_dir.join("libraries"), |p, c| p.join(c));
    events(Event::Step(msg!("s.loader", lib.display())));
    fs::write(&lib, &payload.loader)?;

    // Older MiracleLoader versions for this Minecraft go.
    for old in installed_ids(mc_dir, Some(minecraft)) {
        if old != id {
            fs::remove_dir_all_if_exists(&mc_dir.join("versions").join(&old))?;
        }
    }
    events(Event::Step(msg!("s.version", id)));
    let dir = mc_dir.join("versions").join(&id);
    fs::write(&dir.join(format!("{id}.json")), json::write(&version_json(payload, minecraft, time)))?;
    // No jar next to the JSON: the launcher downloads the game's jar there from the downloads it
    // inherits. Fabric's installer leaves an empty one, which the official launcher replaces
    // (its sha1 is wrong) but TLauncher starts the game with, and finds no game in it. One left by
    // 1.52.0 goes.
    let jar = dir.join(format!("{id}.jar"));
    if jar.is_file() && std::fs::metadata(&jar).map(|m| m.len() == 0).unwrap_or(false) {
        std::fs::remove_file(&jar).map_err(|e| Error::io(&jar, e))?;
    }
    remove_unused_libraries(mc_dir)?;

    let name = profile_name(minecraft);
    events(Event::Step(msg!("s.profile", name)));
    let game = game_dir(mc_dir, minecraft);
    let profiles_file = mc_dir.join("launcher_profiles.json");
    let mut profiles = if profiles_file.is_file() {
        fs::read_json(&profiles_file)?
    } else {
        json!({"profiles": {}, "settings": {}, "version": 3})
    };
    if !profiles.get("profiles").is_some_and(Value::is_object) {
        profiles["profiles"] = Value::Object(Map::new());
    }
    let key = profile_key(minecraft);
    let list = profiles["profiles"].as_object_mut().unwrap();
    let created = list.get(&key).and_then(|p| p.get("created")).cloned().unwrap_or_else(|| Value::String(time.into()));
    let mut p = list.get(&key).and_then(Value::as_object).cloned().unwrap_or_default();
    p.insert("name".into(), Value::String(name.clone()));
    p.insert("type".into(), Value::String("custom".into()));
    p.insert("created".into(), created);
    p.insert("lastUsed".into(), Value::String(time.into()));
    p.insert("icon".into(), Value::String(icon_data_url()));
    p.insert("lastVersionId".into(), Value::String(id.clone()));
    p.insert("gameDir".into(), Value::String(game.to_string_lossy().into_owned()));
    list.insert(key, Value::Object(p));
    fs::write(&profiles_file, json::write(&profiles))?;

    let mods = game.join("mods");
    fs::create_dir_all(&mods)?;
    let (copy, skipped) = payload.mods_for(extras, minecraft);
    if versions::below_library_floor(minecraft) && !skipped.is_empty() {
        events(Event::Note(msg!("s.old", minecraft, versions::LIBRARY_FLOOR)));
    } else {
        for (file, floor) in skipped {
            events(Event::Note(msg!("s.skip", file, floor, minecraft)));
        }
    }
    for (file, bytes) in copy {
        events(Event::Step(msg!("s.mod", file)));
        fs::write(&mods.join(file), bytes)?;
    }
    Ok(name)
}

pub fn icon_data_url() -> String {
    use base64::Engine;
    format!("data:image/png;base64,{}", base64::engine::general_purpose::STANDARD.encode(ICON))
}

/// MiracleLoader's version ids in versions/, for one Minecraft version or all.
pub fn installed_ids(mc_dir: &Path, minecraft: Option<&str>) -> Vec<String> {
    let mut out: Vec<String> = std::fs::read_dir(mc_dir.join("versions"))
        .map(|rd| {
            rd.flatten()
                .map(|e| e.file_name().to_string_lossy().into_owned())
                .filter(|n| n.starts_with(PREFIX))
                .filter(|n| mc_dir.join("versions").join(n).join(format!("{n}.json")).is_file())
                .filter(|n| minecraft.is_none_or(|mc| inherits(mc_dir, n).as_deref() == Some(mc)))
                .collect()
        })
        .unwrap_or_default();
    out.sort();
    out
}

fn inherits(mc_dir: &Path, id: &str) -> Option<String> {
    let v = fs::read_json(&mc_dir.join("versions").join(id).join(format!("{id}.json"))).ok()?;
    v.get("inheritsFrom").and_then(Value::as_str).map(str::to_string)
}

/// The Minecraft versions MiracleLoader is installed for, with the loader's version.
pub fn installed(mc_dir: &Path) -> Vec<(String, String)> {
    installed_ids(mc_dir, None)
        .into_iter()
        .filter_map(|id| {
            let mc = inherits(mc_dir, &id)?;
            let loader = id.strip_prefix(PREFIX)?.strip_suffix(&format!("-{mc}"))?.to_string();
            Some((mc, loader))
        })
        .collect()
}

/// Loader jars under libraries/ that no MiracleLoader version uses any more.
fn remove_unused_libraries(mc_dir: &Path) -> Result<()> {
    let base = mc_dir.join("libraries/io/github/hronosin/miracle-loader");
    let used: Vec<String> = installed(mc_dir).into_iter().map(|(_, l)| l).collect();
    if let Ok(rd) = std::fs::read_dir(&base) {
        for e in rd.flatten() {
            let v = e.file_name().to_string_lossy().into_owned();
            if !used.contains(&v) {
                fs::remove_dir_all_if_exists(&e.path())?;
            }
        }
    }
    // Empty parents too, up to libraries/.
    let mut d = base;
    while d != mc_dir.join("libraries") && std::fs::remove_dir(&d).is_ok() {
        d = d.parent().unwrap().to_path_buf();
    }
    Ok(())
}

/// Removes the version(s) for this Minecraft, their profile, unused loader jars, and the mods the
/// installer put in that are still as it put them; the profile's game folder (worlds) stays.
pub fn uninstall(mc_dir: &Path, minecraft: &str, payload: &Payload, events: &mut dyn FnMut(Event)) -> Result<bool> {
    let ids = installed_ids(mc_dir, Some(minecraft));
    for id in &ids {
        events(Event::Step(msg!("s.remove", id)));
        fs::remove_dir_all_if_exists(&mc_dir.join("versions").join(id))?;
    }
    remove_unused_libraries(mc_dir)?;
    let profiles_file = mc_dir.join("launcher_profiles.json");
    let mut had_profile = false;
    if profiles_file.is_file() {
        let mut profiles = fs::read_json(&profiles_file)?;
        if let Some(list) = profiles.get_mut("profiles").and_then(Value::as_object_mut) {
            let before = list.len();
            list.retain(|_, p| {
                let v = p.get("lastVersionId").and_then(Value::as_str).unwrap_or("");
                !(v.starts_with(PREFIX) && v.ends_with(&format!("-{minecraft}")))
            });
            had_profile = list.len() != before;
        }
        if had_profile {
            fs::write(&profiles_file, json::write(&profiles))?;
        }
    }
    let mods = game_dir(mc_dir, minecraft).join("mods");
    for file in MOD_FILES {
        let p = mods.join(file);
        let ours = [&payload.toolchain, &payload.horizon, &payload.opwgb, &payload.embroidery]
            .iter()
            .filter_map(|b| b.as_deref())
            .any(|b| std::fs::read(&p).is_ok_and(|have| have == b));
        if ours {
            fs::remove_file_if_exists(&p)?;
        }
    }
    Ok(!ids.is_empty() || had_profile)
}
