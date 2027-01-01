//! Finding a Java 25 (MiracleLoader's, the baker's and the game's), and when there is none,
//! fetching one: Eclipse Temurin 25 from Adoptium, its published SHA-256 checked, unpacked into
//! MIRACLE_HOME/java, where the next run finds it. Where it looks, in order (the loader's
//! Resurrection looks the same way): `-Dmiracle.java` or MIRACLE_JAVA (a Java home or a `java`
//! binary), JAVA_HOME, then, unless `-Dmiracle.javaSearch=explicit`, every `java` on the PATH and
//! the usual places; the first that is 25 or newer (and a JDK, where javac is needed) wins.

use std::collections::HashSet;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};

use sha2::{Digest, Sha256};

use crate::env::{self, Env, Os};
use crate::error::{At, Fail, Res};
use crate::http;
use crate::json;

pub const NEEDED: u32 = 25;

#[derive(Debug, Clone, PartialEq)]
pub struct Java {
    /// the `java` binary
    pub java: PathBuf,
    pub major: u32,
}

impl Java {
    /// The Java home: bin/java's grandparent.
    pub fn home(&self) -> PathBuf {
        self.java.parent().and_then(Path::parent).map(Path::to_path_buf).unwrap_or_default()
    }

    /// Its javac, if it's a JDK.
    pub fn javac(&self) -> Option<PathBuf> {
        let os = Os::current();
        let j = self.java.parent()?.join(os.exe("javac"));
        j.is_file().then_some(j)
    }
}

/// Every java binary worth asking, in the order they're tried.
pub fn candidates(os: Os, env: Env, explicit_only: bool) -> Vec<PathBuf> {
    let mut out: Vec<PathBuf> = Vec::new();
    let exe = os.exe("java");
    let explicit = env::prop_in("miracle.java", env).filter(|s| !s.trim().is_empty()).or_else(|| env("MIRACLE_JAVA"));
    if let Some(e) = explicit.filter(|s| !s.trim().is_empty()) {
        home_or_binary(&mut out, Path::new(e.trim()), &exe);
    }
    if let Some(h) = env("JAVA_HOME").filter(|s| !s.is_empty()) {
        home_or_binary(&mut out, Path::new(&h), &exe);
    }
    if explicit_only {
        return out;
    }
    if let Some(path) = env("PATH") {
        for dir in path.split(os.path_separator()) {
            if !dir.is_empty() {
                add_binary(&mut out, Path::new(dir).join(&exe));
            }
        }
    }
    // what this tool fetched before
    let ours = env::miracle_home_in(os, env).join("java");
    scan(&mut out, &ours, 0, &exe);
    for root in roots(os, env) {
        scan(&mut out, &root, 0, &exe);
    }
    out
}

fn roots(os: Os, env: Env) -> Vec<PathBuf> {
    let home = env::user_home_in(os, env);
    let mut r: Vec<PathBuf> = Vec::new();
    if os != Os::Windows {
        for s in ["/usr/lib/jvm", "/usr/lib64/jvm", "/usr/java", "/usr/local/java", "/opt", "/opt/java", "/opt/jdk", "/Library/Java/JavaVirtualMachines"] {
            r.push(PathBuf::from(s));
        }
        for s in [
            "Library/Java/JavaVirtualMachines",
            ".jdks",
            ".sdkman/candidates/java",
            ".local/share/PrismLauncher/java",
            ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/java",
            ".local/share/multimc/java",
            ".minecraft/runtime",
            "Library/Application Support/PrismLauncher/java",
            "Library/Application Support/minecraft/runtime",
        ] {
            r.push(home.join(s));
        }
    } else {
        r.push(home.join(".jdks"));
    }
    for v in ["ProgramFiles", "ProgramW6432", "ProgramFiles(x86)"] {
        if let Some(pf) = env(v) {
            for vendor in ["Java", "Eclipse Adoptium", "Zulu", "Microsoft", "BellSoft", "Amazon Corretto", "Eclipse Foundation", "OpenJDK"] {
                r.push(PathBuf::from(&pf).join(vendor));
            }
        }
    }
    if let Some(a) = env("APPDATA") {
        r.push(PathBuf::from(&a).join("PrismLauncher").join("java"));
        r.push(PathBuf::from(&a).join(".minecraft").join("runtime"));
    }
    if let Some(l) = env("LOCALAPPDATA") {
        r.push(PathBuf::from(&l).join("Packages").join("Microsoft.4297127D64EC6_8wekyb3d8bbwe").join("LocalCache").join("Local").join("runtime"));
    }
    r
}

fn scan(out: &mut Vec<PathBuf>, dir: &Path, depth: u32, exe: &str) {
    if depth > 4 || !dir.is_dir() {
        return;
    }
    let bin = dir.join("bin").join(exe);
    if bin.is_file() {
        add_binary(out, bin);
        return;
    }
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    let mut kids: Vec<PathBuf> = rd.filter_map(|e| e.ok().map(|e| e.path())).collect();
    kids.sort();
    for k in kids {
        if k.is_dir() && !k.file_name().unwrap().to_string_lossy().starts_with('.') {
            scan(out, &k, depth + 1, exe);
        }
    }
}

fn home_or_binary(out: &mut Vec<PathBuf>, f: &Path, exe: &str) {
    if f.is_file() {
        add_binary(out, f.to_path_buf());
    } else {
        add_binary(out, f.join("bin").join(exe));
        add_binary(out, f.join("Contents").join("Home").join("bin").join(exe));
    }
}

fn add_binary(out: &mut Vec<PathBuf>, f: PathBuf) {
    if f.is_file() && !out.contains(&f) {
        out.push(f);
    }
}

/// "1.8" is 8, "21" is 21, "25.0.1" is 25.
pub fn major(v: &str) -> u32 {
    let parts: Vec<&str> = v.trim().split(['.', '+', '_', '-']).collect();
    let first: u32 = match parts[0].parse() {
        Ok(n) => n,
        Err(_) => return 0,
    };
    if first == 1 && parts.len() > 1 {
        return parts[1].parse().unwrap_or(0);
    }
    first
}

/// A Java's major version: from its `release` file, or by asking it. 0 if neither works.
pub fn version(java: &Path) -> u32 {
    if let Some(home) = java.parent().and_then(Path::parent) {
        if let Ok(text) = std::fs::read_to_string(home.join("release")) {
            for line in text.lines() {
                if let Some(v) = line.strip_prefix("JAVA_VERSION=") {
                    return major(&v.replace('"', ""));
                }
            }
        }
    }
    let Ok(out) = Command::new(java).args(["-XshowSettings:properties", "-version"]).stdin(Stdio::null()).output() else {
        return 0;
    };
    let text = format!("{}{}", String::from_utf8_lossy(&out.stdout), String::from_utf8_lossy(&out.stderr));
    let mut m = 0;
    for line in text.lines() {
        if let Some(i) = line.find("java.specification.version = ") {
            m = major(line[i + "java.specification.version = ".len()..].split_whitespace().next().unwrap_or(""));
        }
    }
    m
}

/// The first Java 25 or newer (with javac if `jdk`), or None.
pub fn find(jdk: bool) -> Option<Java> {
    let explicit = env::prop("miracle.javaSearch").as_deref() == Some("explicit");
    let mut seen = HashSet::new();
    for bin in candidates(Os::current(), &env::real_env, explicit) {
        let key = std::fs::canonicalize(&bin).unwrap_or_else(|_| bin.clone());
        if !seen.insert(key) {
            continue;
        }
        let major = version(&bin);
        if major >= NEEDED {
            let j = Java { java: bin, major };
            if !jdk || j.javac().is_some() {
                return Some(j);
            }
        }
    }
    None
}

/// A Java 25 to run with: one on this machine, or Temurin fetched into MIRACLE_HOME/java.
/// MIRACLE_JAVA_DOWNLOAD=0 (or -Dmiracle.javaDownload=false) turns fetching off.
pub fn require(jdk: bool, why: &str) -> Res<Java> {
    if let Some(j) = find(jdk) {
        return Ok(j);
    }
    let off = |v: Option<String>| v.is_some_and(|v| v == "0" || v.eq_ignore_ascii_case("false"));
    if off(env::var("MIRACLE_JAVA_DOWNLOAD")) || off(env::prop("miracle.javaDownload")) {
        return Err(Fail::Heresy(format!(
            "{why} needs a Java {NEEDED}{}, and there's none here (JAVA_HOME, MIRACLE_JAVA, the PATH and the usual places were searched). \
             Install one (winget install EclipseAdoptium.Temurin.25.JDK; Fedora: sudo dnf install java-25-openjdk-devel), \
             or allow the tool to fetch one: unset MIRACLE_JAVA_DOWNLOAD.",
            if jdk { " JDK" } else { "" }
        )));
    }
    provision(Os::current(), std::env::consts::ARCH)
}

/// Adoptium's name for an architecture.
pub fn adoptium_arch(rust_arch: &str) -> &str {
    match rust_arch {
        "x86_64" => "x64",
        "aarch64" => "aarch64",
        "x86" => "x32",
        "arm" => "arm",
        "powerpc64" => "ppc64le",
        other => other,
    }
}

/// Where the latest Temurin 25 JDK is described: link, size and SHA-256.
pub fn assets_url(os: Os, arch: &str) -> String {
    format!(
        "https://api.adoptium.net/v3/assets/latest/{NEEDED}/hotspot?architecture={}&image_type=jdk&os={}&vendor=eclipse",
        adoptium_arch(arch),
        os.adoptium()
    )
}

/// Fetches Temurin 25 (a JDK: bake needs javac) into MIRACLE_HOME/java/temurin-25-jdk.
pub fn provision(os: Os, arch: &str) -> Res<Java> {
    let root = env::miracle_home().join("java");
    let dest = root.join(format!("temurin-{NEEDED}-jdk"));
    if let Some(j) = installed(&dest, os) {
        return Ok(j);
    }
    eprintln!("No Java {NEEDED} here. Fetching Eclipse Temurin {NEEDED} (a JDK) from Adoptium into {} ...", dest.display());
    let url = assets_url(os, arch);
    let listing = json::parse(&http::text(&url)?).map_err(|e| Fail::io(format!("Adoptium's answer: {e}")))?;
    let first = listing.arr().first().ok_or_else(|| Fail::io(format!("Adoptium has no Temurin {NEEDED} for {} {}", os.adoptium(), adoptium_arch(arch))))?;
    let link = first.str(&["binary", "package", "link"]).ok_or_else(|| Fail::io("Adoptium's answer has no download link".to_string()))?;
    let name = first.str(&["binary", "package", "name"]).unwrap_or_else(|| "temurin.archive".into());
    let checksum = first.str(&["binary", "package", "checksum"]).ok_or_else(|| Fail::io("Adoptium's answer has no checksum".to_string()))?;
    let data = http::bytes(&link)?;
    let got = http::hex(&Sha256::digest(&data));
    if !got.eq_ignore_ascii_case(&checksum) {
        return Err(Fail::io(format!("checksum mismatch for {link}: SHA-256 {got}, Adoptium says {checksum}")));
    }
    std::fs::create_dir_all(&root).at(&root)?;
    let tmp = root.join(format!(".unpacking-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&tmp);
    std::fs::create_dir_all(&tmp).at(&tmp)?;
    if name.ends_with(".zip") {
        unzip(&data, &tmp)?;
    } else {
        let gz = flate2::read::GzDecoder::new(&data[..]);
        let mut ar = tar::Archive::new(gz);
        ar.set_preserve_permissions(true);
        ar.unpack(&tmp).at(&tmp)?;
    }
    // the archive holds one folder, jdk-25.0.x+y: that folder becomes dest
    let inner = std::fs::read_dir(&tmp).at(&tmp)?.filter_map(|e| e.ok()).map(|e| e.path()).find(|p| p.is_dir()).unwrap_or(tmp.clone());
    let _ = std::fs::remove_dir_all(&dest);
    std::fs::rename(&inner, &dest).map_err(|e| Fail::fs2(&e, &inner, Some(&dest)))?;
    let _ = std::fs::remove_dir_all(&tmp);
    let j = installed(&dest, os).ok_or_else(|| Fail::io(format!("Temurin unpacked into {}, but there's no bin/java in it", dest.display())))?;
    eprintln!("Temurin {} is in {}.", j.major, dest.display());
    Ok(j)
}

fn installed(dest: &Path, os: Os) -> Option<Java> {
    let exe = os.exe("java");
    for bin in [dest.join("bin").join(&exe), dest.join("Contents").join("Home").join("bin").join(&exe)] {
        if bin.is_file() {
            let major = version(&bin);
            if major >= NEEDED {
                return Some(Java { java: bin, major });
            }
        }
    }
    None
}

fn unzip(data: &[u8], into: &Path) -> Res<()> {
    let mut zip = zip::ZipArchive::new(std::io::Cursor::new(data)).map_err(|e| Fail::io(e.to_string()))?;
    for i in 0..zip.len() {
        let mut e = zip.by_index(i).map_err(|e| Fail::io(e.to_string()))?;
        let Some(rel) = e.enclosed_name() else { continue };
        let out = into.join(rel);
        if e.is_dir() {
            std::fs::create_dir_all(&out).at(&out)?;
            continue;
        }
        std::fs::create_dir_all(out.parent().unwrap()).at(&out)?;
        let mut buf = Vec::new();
        e.read_to_end(&mut buf).at(&out)?;
        std::fs::write(&out, buf).at(&out)?;
        #[cfg(unix)]
        if let Some(mode) = e.unix_mode() {
            use std::os::unix::fs::PermissionsExt;
            let _ = std::fs::set_permissions(&out, std::fs::Permissions::from_mode(mode));
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    #[test]
    fn majors() {
        assert_eq!(major("1.8.0_402"), 8);
        assert_eq!(major("21"), 21);
        assert_eq!(major("25.0.1"), 25);
        assert_eq!(major("25-ea"), 25);
        assert_eq!(major("nope"), 0);
    }

    #[test]
    fn adoptium_names() {
        assert_eq!(
            assets_url(Os::Windows, "x86_64"),
            "https://api.adoptium.net/v3/assets/latest/25/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse"
        );
        assert!(assets_url(Os::Mac, "aarch64").contains("architecture=aarch64&image_type=jdk&os=mac"));
    }

    /// The order, on a fake disk: MIRACLE_JAVA, then JAVA_HOME, then the PATH, then ours.
    #[test]
    fn order_of_candidates() {
        let base = std::env::temp_dir().join(format!("miracle-java-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&base);
        let mk = |p: &str| {
            let f = base.join(p);
            std::fs::create_dir_all(f.parent().unwrap()).unwrap();
            std::fs::write(&f, "").unwrap();
            f
        };
        let explicit = mk("explicit/bin/java");
        let home = mk("home/Contents/Home/bin/java");
        let on_path = mk("path/java");
        let ours = mk("mh/java/temurin-25-jdk/bin/java");
        let m: HashMap<&str, String> = HashMap::from([
            ("MIRACLE_JAVA", base.join("explicit").display().to_string()),
            ("JAVA_HOME", base.join("home").display().to_string()),
            ("PATH", format!("{}:/nonexistent", base.join("path").display())),
            ("MIRACLE_HOME", base.join("mh").display().to_string()),
            ("HOME", base.join("nohome").display().to_string()),
        ]);
        let env = move |k: &str| m.get(k).cloned();
        let c = candidates(Os::Linux, &env, false);
        assert_eq!(&c[..4], &[explicit.clone(), home.clone(), on_path, ours]);
        assert_eq!(candidates(Os::Linux, &env, true), vec![explicit, home]);
        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn windows_places() {
        let m: HashMap<&str, String> = HashMap::from([
            ("ProgramFiles", "C:\\Program Files".to_string()),
            ("APPDATA", "C:\\Users\\Ann\\AppData\\Roaming".to_string()),
            ("USERPROFILE", "C:\\Users\\Ann".to_string()),
        ]);
        let env = move |k: &str| m.get(k).cloned();
        let r = roots(Os::Windows, &env);
        assert!(r.contains(&PathBuf::from("C:\\Program Files").join("Eclipse Adoptium")));
        assert!(r.contains(&PathBuf::from("C:\\Users\\Ann\\AppData\\Roaming").join("PrismLauncher").join("java")));
        assert!(!r.iter().any(|p| p.starts_with("/usr")));
    }
}
