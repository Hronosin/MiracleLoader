//! `miracle pray client|server`: bake the mod, then run Minecraft with MiracleLoader and the mod,
//! in `run/<side>-<version>/`. The client plays offline (singleplayer, no Microsoft account
//! needed); the server asks before accepting Mojang's EULA. An autopsy watches the output for the
//! few deaths worth explaining in plain words.

use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::{Arc, Mutex};
use std::time::{SystemTime, UNIX_EPOCH};

use md5::{Digest, Md5};
use miracle_core::env;
use miracle_core::error::{At, Fail, Res};
use miracle_core::json::Json;
use miracle_core::mojang::{self, Version};
use miracle_core::targets;

use crate::files::{self, classpath};
use crate::project::Project;
use crate::{builder, delegate, heresy, toolchain, yukari, VERSION};

/// What Machina Temporis needs to stand in for sun.misc.Unsafe, should this Java deny it.
const TEMPORIS: [&str; 1] = ["--add-opens=java.base/java.nio=ALL-UNNAMED"];

pub struct Options {
    pub side: String,
    pub version: Option<String>,
    pub build: bool,
    pub eula: bool,
    pub username: String,
    /// more JVM options (--jvm, repeatable), after pray's own, so they win
    pub jvm: Vec<String>,
    pub extra: Vec<String>,
}

pub fn pray(p: &Project, o: Options) -> Res<i32> {
    if o.side != "client" && o.side != "server" {
        return heresy(format!("pray what? client or server, not '{}'", o.side));
    }
    let m = if o.build { builder::build(p)? } else { p.jar() };
    if !m.is_file() {
        return heresy(format!("No baked mod at {}. Run without --no-build.", m.display()));
    }
    let version = o.version.clone().unwrap_or_else(|| p.minecraft.clone());
    if version != p.minecraft && !targets::expand(&p.targets)?.contains(&version) {
        println!("Note: {version} isn't in this project's targets [{}]; the loader will say what it thinks of that.", p.targets.join(", "));
    }
    let v = mojang::version(&version)?;
    let run = p.dir.join("run").join(format!("{}-{version}", o.side));
    let mods = run.join("mods");
    std::fs::create_dir_all(&mods).at(&mods)?;
    // Only this mod's own earlier builds: <id>-<version>.jar, the version starting with a digit.
    let prefix = format!("{}-", p.id);
    for f in files::list(&mods)? {
        let n = files::name(&f);
        let ours = n.strip_prefix(&prefix).is_some_and(|rest| {
            rest.starts_with(|c: char| c.is_ascii_digit()) && rest.ends_with(".jar") && !rest.contains('/')
        });
        if ours {
            std::fs::remove_file(&f).at(&f)?;
        }
    }
    files::copy(&m, &mods.join(files::name(&m)))?;
    let library = mods.join("miracle-toolchain.jar");
    let horizon = mods.join("event-horizon.jar");
    if p.uses_horizon() {
        files::copy(&toolchain::horizon_jar(p.horizon_experimental())?, &horizon)?;
    } else if horizon.exists() {
        std::fs::remove_file(&horizon).at(&horizon)?;
    }
    if p.uses_toolchain() {
        files::copy(&toolchain::toolchain_jar()?, &library)?;
    } else if library.exists() {
        std::fs::remove_file(&library).at(&library)?;
    }
    for other in &p.against {
        // the mods among them come along, so entanglements can be tried; plain libraries don't
        let f = std::fs::File::open(other).at(other)?;
        let is_mod = zip::ZipArchive::new(f).map(|z| z.index_for_name("miracle.mod.toml").is_some()).unwrap_or(false);
        if is_mod {
            files::copy(other, &mods.join(files::name(other)))?;
        }
    }
    let java = toolchain::java("miracle pray")?;
    let mut cmd = vec![java.java.display().to_string()];
    if o.side == "server" {
        server(&v, &run, cmd, &o)
    } else {
        client(&v, &run, &mut cmd, &o)?;
        launch(&cmd, &run, &v)
    }
}

fn server(v: &Version, run: &Path, mut cmd: Vec<String>, o: &Options) -> Res<i32> {
    let eula = run.join("eula.txt");
    if o.eula {
        files::write(&eula, "# Accepted with miracle pray --eula: https://aka.ms/MinecraftEULA\neula=true\n")?;
    }
    if !eula.is_file() || !files::read(&eula)?.contains("eula=true") {
        println!(
            "Mojang wants you to accept the Minecraft EULA before a server may run.\nUnlike our EULA, theirs is real: https://aka.ms/MinecraftEULA\nIf you agree, pray again with --eula."
        );
        return Ok(1);
    }
    let props = run.join("server.properties");
    if !props.is_file() {
        files::write(
            &props,
            "# Written once by miracle pray. A dev server: local only, offline logins allowed.
server-ip=127.0.0.1
online-mode=false
white-list=false
spawn-protection=0
motd=A MiracleToolChain server. Pray responsibly.
",
        )?;
        println!("Wrote a dev server.properties: localhost only, offline logins allowed.");
    }
    server_command(v, &mut cmd, o)?;
    launch(&cmd, run, v)
}

/// The server's command line after the java executable.
pub fn server_command(v: &Version, cmd: &mut Vec<String>, o: &Options) -> Res<()> {
    let s = mojang::server(v)?;
    let mut cp = vec![toolchain::loader_jar()?, s.jar.clone()];
    cp.extend(s.libraries.iter().cloned());
    cmd.extend(["-Xmx2G", "--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow"].map(String::from));
    cmd.extend(TEMPORIS.map(String::from));
    cmd.extend(o.jvm.iter().cloned());
    cmd.extend(["-Dmiracle.target=net.minecraft.server.Main".to_string(), "-cp".into(), classpath(&cp)]);
    cmd.extend(["io.github.hronosin.miracle.MiracleMain", "nogui"].map(String::from));
    cmd.extend(o.extra.iter().cloned());
    Ok(())
}

/// The client's command line after the java executable.
pub fn client(v: &Version, run: &Path, cmd: &mut Vec<String>, o: &Options) -> Res<()> {
    let client = mojang::client_jar(v)?;
    let libs = mojang::libraries(v)?;
    let asset_index = mojang::assets(v)?;
    let natives = v.dir.join("natives");
    std::fs::create_dir_all(&natives).at(&natives)?;
    mojang::extract_natives(v, &natives)?;

    let mut cp = vec![toolchain::loader_jar()?];
    cp.extend(libs);
    cp.push(client);
    let name = o.username.clone();
    let vars: Vec<(&str, String)> = vec![
        ("natives_directory", natives.display().to_string()),
        ("launcher_name", "MiracleToolChain".into()),
        ("launcher_version", VERSION.into()),
        ("classpath", classpath(&cp)),
        ("auth_player_name", name.clone()),
        ("version_name", v.id.clone()),
        ("game_directory", run.display().to_string()),
        ("assets_root", mojang::mc().join("assets").display().to_string()),
        ("assets_index_name", asset_index),
        // Offline: the same UUID vanilla derives for an offline player of this name.
        ("auth_uuid", offline_uuid(&name)),
        ("auth_access_token", "0".into()),
        ("clientid", String::new()),
        ("auth_xuid", String::new()),
        ("user_type", "legacy".into()),
        ("version_type", "MiracleToolChain".into()),
    ];
    cmd.extend(["-Xms1G", "-Xmx4G"].map(String::from));
    let jvm = arguments(v.json.get(&["arguments", "jvm"]), &vars);
    let has_cp = jvm.iter().any(|a| a == "-cp");
    cmd.extend(jvm);
    if !has_cp {
        cmd.push("-cp".into());
        cmd.push(classpath(&cp));
    }
    if !cmd.iter().any(|a| a == "--enable-native-access=ALL-UNNAMED") {
        cmd.push("--enable-native-access=ALL-UNNAMED".into());
    }
    cmd.extend(TEMPORIS.map(String::from));
    cmd.extend(o.jvm.iter().cloned());
    let main = v.json.get(&["mainClass"]).map(Json::java_string).unwrap_or_else(|| "null".into());
    cmd.push(format!("-Dmiracle.target={main}"));
    cmd.push("io.github.hronosin.miracle.MiracleMain".into());
    cmd.extend(arguments(v.json.get(&["arguments", "game"]), &vars));
    cmd.extend(o.extra.iter().cloned());
    Ok(())
}

/// UUID.nameUUIDFromBytes("OfflinePlayer:" + name), without dashes.
pub fn offline_uuid(name: &str) -> String {
    let mut h: [u8; 16] = Md5::digest(format!("OfflinePlayer:{name}").as_bytes()).into();
    h[6] = (h[6] & 0x0f) | 0x30;
    h[8] = (h[8] & 0x3f) | 0x80;
    miracle_core::http::hex(&h)
}

/// Mojang's argument lists: plain strings, plus entries that apply only when their rules allow.
fn arguments(list: Option<&Json>, vars: &[(&str, String)]) -> Vec<String> {
    let mut out = Vec::new();
    let Some(list) = list else { return out };
    for a in list.arr() {
        match a {
            Json::Str(s) => out.push(substitute(s, vars)),
            _ => {
                if mojang::rules_allow(a.get(&["rules"])) {
                    match a.get(&["value"]) {
                        Some(Json::Str(s)) => out.push(substitute(s, vars)),
                        Some(v) => out.extend(v.arr().iter().map(|x| substitute(&x.java_string(), vars))),
                        None => {}
                    }
                }
            }
        }
    }
    out
}

/// In Map.ofEntries' (unspecified, but fixed) order each var is replaced once, one after the
/// other; no value holds another's ${...}, so the order doesn't matter.
fn substitute(s: &str, vars: &[(&str, String)]) -> String {
    let mut s = s.to_string();
    for (k, v) in vars {
        s = s.replace(&format!("${{{k}}}"), v);
    }
    s
}

/// -Dmiracle.showCommand=true (through JDK_JAVA_OPTIONS, as for the Java tool) or MIRACLE_SHOW_COMMAND=1.
fn show_command() -> bool {
    env::prop_true("miracle.showCommand") || env::var("MIRACLE_SHOW_COMMAND").is_some_and(|v| v == "1" || v.eq_ignore_ascii_case("true"))
}

fn launch(cmd: &[String], run: &Path, v: &Version) -> Res<i32> {
    println!("Praying for Minecraft {} in {} ...", v.id, run.display());
    if show_command() {
        println!("{}", cmd.join(" "));
    }
    let _ = std::io::stdout().flush();
    let started = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0);
    let mut child = Command::new(&cmd[0])
        .args(&cmd[1..])
        .current_dir(run)
        .stdin(Stdio::inherit())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .map_err(|e| Fail::io(format!("couldn't start {}: {}", cmd[0], miracle_core::error::reason(&e))))?;
    let autopsy = Arc::new(Mutex::new(None::<Cause>));
    let out = pump(child.stdout.take().unwrap(), false, autopsy.clone());
    let err = pump(child.stderr.take().unwrap(), true, autopsy.clone());
    let status = child.wait().map_err(|e| Fail::io(e.to_string()))?;
    let code = delegate::code_of(status);
    let _ = out.join();
    let _ = err.join();
    let report = newest_crash_report(run, started);
    let cause = *autopsy.lock().unwrap();
    if code == 0 && report.is_none() && !cause.is_some_and(|c| c.fatal()) {
        println!("Amen.");
        return Ok(0);
    }
    you_died(code, report.as_deref(), cause);
    Ok(if code == 0 { 1 } else { code })
}

/// The game didn't leave peacefully. Say so the way it deserves, and point at the evidence.
fn you_died(code: i32, report: Option<&Path>, cause: Option<Cause>) {
    println!("\n==================================================\n                   YOU DIED\n==================================================");
    println!("{}", if code != 0 { format!("The game left with exit code {code}.") } else { "The game crashed, then left politely.".into() });
    if let Some(r) = report {
        println!("Crash report: {}", r.display());
    }
    match cause {
        Some(c) => println!("What killed it: {}", c.meaning()),
        None => println!("Read the log above, fix, and pray again. (Light a bonfire first next time: miracle bonfire)"),
    }
    if let Some(remark) = yukari::says(Some(&yukari::on_death(cause, code))) {
        println!("{remark}");
    }
}

/// A crash report written since `since`, or None.
fn newest_crash_report(run: &Path, since: i64) -> Option<PathBuf> {
    let reports = run.join("crash-reports");
    let rd = std::fs::read_dir(reports).ok()?;
    rd.flatten()
        .map(|e| e.path())
        .filter(|f| f.to_string_lossy().ends_with(".txt"))
        .filter_map(|f| {
            let m = std::fs::metadata(&f).and_then(|m| m.modified()).ok()?;
            let ms = m.duration_since(UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0);
            (ms >= since).then_some((m, f))
        })
        .max_by_key(|(m, _)| *m)
        .map(|(_, f)| f)
}

/// Copies the game's output through untouched, showing each line to the autopsy.
fn pump<R: Read + Send + 'static>(mut input: R, err: bool, found: Arc<Mutex<Option<Cause>>>) -> std::thread::JoinHandle<()> {
    std::thread::spawn(move || {
        let mut buf = [0u8; 8192];
        let mut line: Vec<u8> = Vec::new();
        loop {
            let n = match input.read(&mut buf) {
                Ok(0) | Err(_) => break,
                Ok(n) => n,
            };
            if err {
                let mut e = std::io::stderr().lock();
                let _ = e.write_all(&buf[..n]);
                let _ = e.flush();
            } else {
                let mut o = std::io::stdout().lock();
                let _ = o.write_all(&buf[..n]);
                let _ = o.flush();
            }
            for &b in &buf[..n] {
                if b == b'\n' {
                    see(&line, &found);
                    line.clear();
                } else if line.len() < 4096 {
                    line.push(b);
                }
            }
        }
        if !line.is_empty() {
            see(&line, &found);
        }
    })
}

fn see(line: &[u8], found: &Mutex<Option<Cause>>) {
    let mut f = found.lock().unwrap();
    if f.is_some() {
        return;
    }
    // ISO-8859-1: every byte one char, as the Java autopsy reads it
    let text: String = line.iter().map(|&b| b as char).collect();
    *f = Cause::of(&text);
}

/// A known way to die: what the output says, what it means, and what Yukari makes of it.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Cause {
    NoGraphics,
    NoDisplay,
    PortTaken,
    NoMemory,
}

impl Cause {
    const ALL: [Cause; 4] = [Cause::NoGraphics, Cause::NoDisplay, Cause::PortTaken, Cause::NoMemory];

    /// Whether it's a death even when the game exits with 0 (the client does, after "no backend").
    pub fn fatal(self) -> bool {
        matches!(self, Cause::NoGraphics | Cause::NoDisplay)
    }

    pub fn meaning(self) -> &'static str {
        match self {
            Cause::NoGraphics => "No usable graphics: the game couldn't get OpenGL (or Vulkan) from the graphics driver. In a virtual machine or over Remote Desktop that's normal: give the machine a real GPU driver, use Mesa's software OpenGL (on Windows: mesa-dist-win, 'Core desktop OpenGL drivers'), or test with 'miracle pray server', which needs no graphics at all.",
            Cause::NoDisplay => "No display to open a window on: this looks like a session without a desktop (SSH, a container, a service). Run it from a desktop session, use 'miracle pray server', or, if you like pain, xvfb-run.",
            Cause::PortTaken => "The port is taken: something (probably another server, maybe one you forgot) is already listening on it. Stop that one, or change server-port in server.properties in the run folder.",
            Cause::NoMemory => "Out of memory. Give the game more before praying: JDK_JAVA_OPTIONS=-Xmx4G (set it in the terminal first; on Windows: set JDK_JAVA_OPTIONS=-Xmx4G, or $env:JDK_JAVA_OPTIONS=\"-Xmx4G\" in PowerShell).",
        }
    }

    fn signs(self) -> &'static [&'static str] {
        match self {
            Cause::NoGraphics => &[
                "No context is current",
                "No supported graphics backend was found",
                "WGL: The driver does not appear to support OpenGL",
                "Could not create GL context",
                "Failed to create OpenGL context",
                "Pixel format not accelerated",
            ],
            Cause::NoDisplay => &["Unable to initialize SDL: No available video device", "No X11 DISPLAY variable was set", "The DISPLAY environment variable is missing"],
            Cause::PortTaken => &["FAILED TO BIND TO PORT", "Address already in use"],
            Cause::NoMemory => &["java.lang.OutOfMemoryError"],
        }
    }

    pub fn of(line: &str) -> Option<Cause> {
        Cause::ALL.into_iter().find(|c| c.signs().iter().any(|s| line.contains(s)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn offline_uuid_as_vanilla() {
        // UUID.nameUUIDFromBytes("OfflinePlayer:Pilgrim".getBytes(UTF_8))
        let u = offline_uuid("Pilgrim");
        assert_eq!(u, "ea259fdb0ce433f39b7428c79aa5adeb");
        assert_eq!(&u[12..13], "3");
        assert!("89ab".contains(&u[16..17]));
    }

    #[test]
    fn causes() {
        assert_eq!(Cause::of("[12:00] FAILED TO BIND TO PORT!"), Some(Cause::PortTaken));
        assert_eq!(Cause::of("Exception: java.lang.OutOfMemoryError: heap"), Some(Cause::NoMemory));
        assert_eq!(Cause::of("all is well"), None);
        assert!(Cause::NoDisplay.fatal() && !Cause::PortTaken.fatal());
    }
}
