//! Java 25: finding one on the machine, or downloading Eclipse Temurin's from Adoptium.

use crate::detect::{Env, Os};
use crate::error::{fs, Error, IoContext, Result};
use crate::msg;
use sha2::{Digest, Sha256};
use std::io::Read;
use std::path::{Path, PathBuf};

pub const NEEDED: u32 = 25;

/// The folder a downloaded Java goes into, under a launcher's `java/` (Prism keeps its own there too,
/// and the Flatpak's sandbox sees it).
pub const DOWNLOAD_DIR: &str = "miracle-temurin-25-jre";

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Java {
    pub home: PathBuf,
    pub major: u32,
    pub version: String,
}

impl Java {
    /// The program a launcher should run: javaw.exe on Windows (no console window), else bin/java.
    pub fn launcher_binary(&self, os: Os) -> PathBuf {
        binary(&self.home, os, true)
    }
}

pub fn binary(home: &Path, os: Os, windowless: bool) -> PathBuf {
    let bin = home.join("bin");
    match os {
        Os::Windows if windowless => bin.join("javaw.exe"),
        Os::Windows => bin.join("java.exe"),
        _ => bin.join("java"),
    }
}

/// A Java home, read from its `release` file (no process is started): `JAVA_VERSION="25.0.1"`.
pub fn probe_home(home: &Path) -> Option<Java> {
    let release = std::fs::read_to_string(home.join("release")).ok()?;
    let line = release.lines().find(|l| l.starts_with("JAVA_VERSION="))?;
    let version = line["JAVA_VERSION=".len()..].trim().trim_matches('"').to_string();
    let major = major_of(&version)?;
    let has_binary = home.join("bin").join("java").is_file() || home.join("bin").join("java.exe").is_file();
    has_binary.then(|| Java { home: home.to_path_buf(), major, version })
}

/// 25.0.1 -> 25, 1.8.0_402 -> 8.
pub fn major_of(version: &str) -> Option<u32> {
    let mut it = version.split(|c: char| !c.is_ascii_digit()).filter(|s| !s.is_empty());
    let first: u32 = it.next()?.parse().ok()?;
    if first == 1 {
        it.next()?.parse().ok()
    } else {
        Some(first)
    }
}

/// What the user typed for --java: a Java home, its bin/java(w)(.exe), or macOS' bundle.
pub fn from_path(p: &Path) -> Option<Java> {
    let mut tries = vec![p.to_path_buf(), p.join("Contents").join("Home")];
    if p.is_file() {
        if let Some(home) = p.parent().and_then(Path::parent) {
            tries.insert(0, home.to_path_buf());
        }
    }
    tries.iter().find_map(|h| probe_home(h))
}

/// Java homes under these folders, a few levels down (java/<name>/, jdk-25/Contents/Home...).
pub fn search(roots: &[PathBuf]) -> Vec<Java> {
    fn walk(dir: &Path, depth: u32, out: &mut Vec<Java>) {
        if let Some(j) = probe_home(dir) {
            if !out.iter().any(|o| o.home == j.home) {
                out.push(j);
            }
            return;
        }
        if depth == 0 {
            return;
        }
        let Ok(rd) = std::fs::read_dir(dir) else { return };
        let mut subs: Vec<PathBuf> = rd.flatten().map(|e| e.path()).filter(|p| p.is_dir()).collect();
        subs.sort();
        for s in subs {
            walk(&s, depth - 1, out);
        }
    }
    let mut out = Vec::new();
    for r in roots {
        walk(r, 3, &mut out);
    }
    out
}

/// Where Javas usually are on this OS, besides the launchers' own folders.
pub fn system_roots(env: &Env) -> Vec<PathBuf> {
    let mut out = Vec::new();
    if let Some(j) = std::env::var_os("JAVA_HOME").filter(|v| !v.is_empty()) {
        out.push(PathBuf::from(j));
    }
    if let Some(path) = std::env::var_os("PATH") {
        for d in std::env::split_paths(&path) {
            let java = d.join(if env.os == Os::Windows { "java.exe" } else { "java" });
            if let Ok(real) = std::fs::canonicalize(&java) {
                if let Some(home) = real.parent().and_then(Path::parent) {
                    out.push(home.to_path_buf());
                }
            }
        }
    }
    let h = &env.home;
    match env.os {
        Os::Windows => {
            for pf in &env.program_files {
                for vendor in ["Eclipse Adoptium", "Java", "Microsoft", "Zulu", "BellSoft", "Amazon Corretto", "Semeru"] {
                    out.push(pf.join(vendor));
                }
            }
            out.push(env.appdata().join(".minecraft").join("runtime"));
            out.push(h.join(".jdks"));
        }
        Os::Linux => {
            for d in ["/usr/lib/jvm", "/usr/lib64/jvm", "/usr/java", "/opt/java", "/opt"] {
                out.push(PathBuf::from(d));
            }
            out.push(h.join(".jdks"));
            out.push(h.join(".sdkman/candidates/java"));
            out.push(h.join(".minecraft/runtime"));
        }
        Os::Mac => {
            out.push(PathBuf::from("/Library/Java/JavaVirtualMachines"));
            out.push(h.join("Library/Java/JavaVirtualMachines"));
            out.push(h.join(".jdks"));
            out.push(h.join(".sdkman/candidates/java"));
        }
    }
    out
}

/// The newest Java 25 or newer among these.
pub fn best(found: &[Java]) -> Option<Java> {
    found.iter().filter(|j| j.major >= NEEDED).max_by_key(|j| j.major).cloned()
}

// --- downloading ---------------------------------------------------------------------------

/// Adoptium's names for this machine: (os, arch, archive extension).
pub fn adoptium_platform(os: Os, arch: &str) -> Option<(&'static str, &'static str, &'static str)> {
    let a = match arch {
        "x86_64" => "x64",
        "aarch64" => "aarch64",
        _ => return None,
    };
    Some(match os {
        Os::Windows => ("windows", a, "zip"),
        Os::Linux => ("linux", a, "tar.gz"),
        Os::Mac => ("mac", a, "tar.gz"),
    })
}

/// The API asked for the latest Temurin 25 JRE.
pub fn adoptium_url(os: &str, arch: &str) -> String {
    format!(
        "https://api.adoptium.net/v3/assets/latest/{NEEDED}/hotspot?architecture={arch}&image_type=jre&os={os}&vendor=eclipse"
    )
}

pub fn user_agent() -> String {
    format!("MiracleLoader-Installer/{}", crate::payload::VERSION)
}

/// One release as the API lists it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Asset {
    pub name: String,
    pub link: String,
    pub sha256: String,
    pub size: u64,
}

/// The first JRE package in the API's answer.
pub fn parse_assets(json: &str) -> Option<Asset> {
    let v = crate::json::parse(json).ok()?;
    let pkg = v.as_array()?.iter().find_map(|a| a.get("binary")?.get("package"))?;
    Some(Asset {
        name: pkg.get("name")?.as_str()?.to_string(),
        link: pkg.get("link")?.as_str()?.to_string(),
        sha256: pkg.get("checksum")?.as_str()?.to_ascii_lowercase(),
        size: pkg.get("size").and_then(|s| s.as_u64()).unwrap_or(0),
    })
}

fn agent() -> ureq::Agent {
    ureq::Agent::config_builder().user_agent(user_agent()).build().into()
}

fn get(url: &str, what: &str, progress: &mut dyn FnMut(u64, u64)) -> Result<Vec<u8>> {
    let fail = |e: &dyn std::fmt::Display| Error(msg!("e.download", what, e));
    let mut resp = agent().get(url).call().map_err(|e| fail(&e))?;
    let total: u64 = resp.headers().get("content-length").and_then(|v| v.to_str().ok()).and_then(|v| v.parse().ok()).unwrap_or(0);
    let mut reader = resp.body_mut().with_config().limit(512 * 1024 * 1024).reader();
    let mut out = Vec::with_capacity(total as usize);
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = reader.read(&mut buf).map_err(|e| fail(&e))?;
        if n == 0 {
            break;
        }
        out.extend_from_slice(&buf[..n]);
        progress(out.len() as u64, total);
    }
    Ok(out)
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let d = Sha256::digest(bytes);
    d.iter().map(|b| format!("{b:02x}")).collect()
}

/// Downloads the latest Temurin 25 JRE for this machine into `dest` (replaced), checking its SHA-256.
pub fn download_temurin(dest: &Path, events: &mut dyn FnMut(crate::Event)) -> Result<Java> {
    let os = Os::current();
    let (aos, arch, _) = adoptium_platform(os, std::env::consts::ARCH)
        .ok_or_else(|| Error(msg!("e.platform", format!("{}-{}", std::env::consts::OS, std::env::consts::ARCH))))?;
    let url = adoptium_url(aos, arch);
    let listing = get(&url, "api.adoptium.net", &mut |_, _| {})?;
    let asset = parse_assets(&String::from_utf8_lossy(&listing))
        .ok_or_else(|| Error(msg!("e.download", "api.adoptium.net", "no JRE in the answer")))?;
    events(crate::Event::Step(msg!("s.java.download", asset.name)));
    let bytes = get(&asset.link, &asset.name, &mut |d, t| events(crate::Event::Progress(d, t.max(asset.size))))?;
    events(crate::Event::Step(msg!("s.java.verify")));
    events(crate::Event::Step(msg!("s.java.unpack", dest.display())));
    install_archive(&bytes, &asset.sha256, &asset.name, dest)
}

/// Checks the archive's SHA-256, then unpacks it into `dest` (its one top folder dropped), through a
/// `.part` folder so a half-unpacked Java is never taken for a whole one.
pub fn install_archive(bytes: &[u8], sha256: &str, name: &str, dest: &Path) -> Result<Java> {
    let got = sha256_hex(bytes);
    if !got.eq_ignore_ascii_case(sha256) {
        return Err(Error(msg!("e.checksum", name, sha256, got)));
    }
    let part =
        dest.with_file_name(format!("{}.part", dest.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default()));
    fs::remove_dir_all_if_exists(&part)?;
    fs::create_dir_all(&part)?;
    if name.ends_with(".zip") {
        unzip(bytes, &part)?;
    } else {
        untar_gz(bytes, &part)?;
    }
    fs::remove_dir_all_if_exists(dest)?;
    std::fs::rename(&part, dest).at(dest)?;
    from_path(dest).ok_or_else(|| Error(msg!("e.nojava", dest.display())))
}

/// An archive entry's path without its first folder, refusing anything that climbs out.
fn strip_first(p: &Path) -> Option<PathBuf> {
    use std::path::Component;
    let mut out = PathBuf::new();
    for (i, c) in p.components().enumerate() {
        match c {
            Component::Normal(n) if i > 0 => out.push(n),
            Component::Normal(_) if i == 0 => {}
            Component::CurDir => {}
            _ => return None,
        }
    }
    (!out.as_os_str().is_empty()).then_some(out)
}

fn unzip(bytes: &[u8], to: &Path) -> Result<()> {
    let bad = |e: &dyn std::fmt::Display| Error(msg!("e.io", to.display(), e));
    let mut z = zip::ZipArchive::new(std::io::Cursor::new(bytes)).map_err(|e| bad(&e))?;
    for i in 0..z.len() {
        let mut f = z.by_index(i).map_err(|e| bad(&e))?;
        let Some(rel) = f.enclosed_name().and_then(|p| strip_first(&p)) else { continue };
        let out = to.join(rel);
        if f.is_dir() {
            fs::create_dir_all(&out)?;
            continue;
        }
        let mut data = Vec::with_capacity(f.size() as usize);
        f.read_to_end(&mut data).map_err(|e| bad(&e))?;
        fs::write(&out, &data)?;
        #[cfg(unix)]
        if let Some(mode) = f.unix_mode() {
            use std::os::unix::fs::PermissionsExt;
            std::fs::set_permissions(&out, std::fs::Permissions::from_mode(mode & 0o777)).at(&out)?;
        }
    }
    Ok(())
}

fn untar_gz(bytes: &[u8], to: &Path) -> Result<()> {
    let bad = |e: &dyn std::fmt::Display| Error(msg!("e.io", to.display(), e));
    let mut t = tar::Archive::new(flate2::read::GzDecoder::new(bytes));
    t.set_preserve_permissions(true);
    for e in t.entries().map_err(|e| bad(&e))? {
        let mut e = e.map_err(|e| bad(&e))?;
        let path = e.path().map_err(|e| bad(&e))?.into_owned();
        let Some(rel) = strip_first(&path) else { continue };
        let out = to.join(rel);
        if let Some(d) = out.parent() {
            fs::create_dir_all(d)?;
        }
        e.unpack(&out).map_err(|x| bad(&x))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::TempDir;

    fn fake_home(dir: &Path, version: &str) {
        std::fs::create_dir_all(dir.join("bin")).unwrap();
        std::fs::write(dir.join("bin/java"), "").unwrap();
        std::fs::write(dir.join("release"), format!("IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"{version}\"\n")).unwrap();
    }

    #[test]
    fn majors() {
        assert_eq!(major_of("25.0.1"), Some(25));
        assert_eq!(major_of("1.8.0_402"), Some(8));
        assert_eq!(major_of("21"), Some(21));
        assert_eq!(major_of(""), None);
    }

    #[test]
    fn finds_the_newest() {
        let t = TempDir::new("java-search");
        fake_home(&t.path().join("java/java-runtime-delta"), "21.0.7");
        fake_home(&t.path().join("java/java-runtime-epsilon"), "25.0.1");
        fake_home(&t.path().join("jvm/jdk-26/Contents/Home"), "26");
        let found = search(&[t.path().join("java"), t.path().join("jvm")]);
        assert_eq!(found.len(), 3);
        assert_eq!(best(&found).unwrap().major, 26);
        let only_old = search(&[t.path().join("java/java-runtime-delta")]);
        assert!(best(&only_old).is_none());
        // --java takes the home, its binary, or a macOS bundle.
        let e = t.path().join("java/java-runtime-epsilon");
        assert_eq!(from_path(&e.join("bin/java")).unwrap().home, e);
        assert_eq!(from_path(&t.path().join("jvm/jdk-26")).unwrap().major, 26);
    }

    #[test]
    fn windows_places() {
        let env = Env {
            os: Os::Windows,
            home: PathBuf::from("C:\\Users\\Иван"),
            appdata: Some(PathBuf::from("C:\\Users\\Иван\\AppData\\Roaming")),
            local_appdata: None,
            xdg_data_home: None,
            program_files: vec![PathBuf::from("C:\\Program Files")],
        };
        let roots: Vec<String> = system_roots(&env).iter().map(|p| p.to_string_lossy().replace('\\', "/")).collect();
        for want in [
            "C:/Program Files/Eclipse Adoptium",
            "C:/Program Files/Microsoft",
            "C:/Program Files/Zulu",
            "C:/Users/Иван/AppData/Roaming/.minecraft/runtime",
        ] {
            assert!(roots.iter().any(|r| r == want), "{want} not in {roots:?}");
        }
    }

    #[test]
    fn binaries() {
        assert_eq!(binary(Path::new("J"), Os::Windows, true), Path::new("J").join("bin").join("javaw.exe"));
        assert_eq!(binary(Path::new("J"), Os::Linux, true), Path::new("J").join("bin").join("java"));
    }

    #[test]
    fn platforms_and_url() {
        assert_eq!(adoptium_platform(Os::Windows, "x86_64"), Some(("windows", "x64", "zip")));
        assert_eq!(adoptium_platform(Os::Linux, "aarch64"), Some(("linux", "aarch64", "tar.gz")));
        assert_eq!(adoptium_platform(Os::Linux, "riscv64"), None);
        assert_eq!(
            adoptium_url("windows", "x64"),
            "https://api.adoptium.net/v3/assets/latest/25/hotspot?architecture=x64&image_type=jre&os=windows&vendor=eclipse"
        );
        assert!(user_agent().starts_with("MiracleLoader-Installer/"));
    }

    #[test]
    fn reads_the_api() {
        let json = r#"[{"binary":{"image_type":"jre","package":{"checksum":"ABC","link":"https://x/OpenJDK25U-jre.zip","name":"OpenJDK25U-jre.zip","size":5}},"version":{"semver":"25"}}]"#;
        assert_eq!(
            parse_assets(json),
            Some(Asset {
                name: "OpenJDK25U-jre.zip".into(),
                link: "https://x/OpenJDK25U-jre.zip".into(),
                sha256: "abc".into(),
                size: 5
            })
        );
        assert_eq!(parse_assets("[]"), None);
    }

    fn zip_of(files: &[(&str, &str)]) -> Vec<u8> {
        let mut w = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
        for (n, c) in files {
            w.start_file(*n, zip::write::SimpleFileOptions::default()).unwrap();
            std::io::Write::write_all(&mut w, c.as_bytes()).unwrap();
        }
        w.finish().unwrap().into_inner()
    }

    #[test]
    fn unpacks_a_checked_zip() {
        let t = TempDir::new("java-zip");
        let z = zip_of(&[
            ("jdk-25.0.1+8-jre/release", "JAVA_VERSION=\"25.0.1\"\n"),
            ("jdk-25.0.1+8-jre/bin/java", "#"),
            ("jdk-25.0.1+8-jre/bin/java.exe", "#"),
        ]);
        let dest = t.path().join("java").join(DOWNLOAD_DIR);
        // A wrong checksum installs nothing.
        let err = install_archive(&z, "00", "x.zip", &dest).unwrap_err();
        assert_eq!(err.0.key, "e.checksum");
        assert!(!dest.exists());
        let j = install_archive(&z, &sha256_hex(&z), "x.zip", &dest).unwrap();
        assert_eq!((j.major, j.home.clone()), (25, dest.clone()));
        assert!(dest.join("bin/java.exe").is_file());
        // Again: replaced, not merged.
        install_archive(&z, &sha256_hex(&z), "x.zip", &dest).unwrap();
        assert!(!t.path().join("java").join(format!("{DOWNLOAD_DIR}.part")).exists());
    }

    #[test]
    fn unpacks_a_tar_gz() {
        let t = TempDir::new("java-tar");
        let mut b = tar::Builder::new(Vec::new());
        for (n, c, mode) in [("jdk/release", "JAVA_VERSION=\"25\"\n", 0o644), ("jdk/bin/java", "#!", 0o755)] {
            let mut h = tar::Header::new_gnu();
            h.set_size(c.len() as u64);
            h.set_mode(mode);
            h.set_cksum();
            b.append_data(&mut h, n, c.as_bytes()).unwrap();
        }
        let tarred = b.into_inner().unwrap();
        let mut gz = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
        std::io::Write::write_all(&mut gz, &tarred).unwrap();
        let bytes = gz.finish().unwrap();
        let dest = t.path().join("j");
        let j = install_archive(&bytes, &sha256_hex(&bytes), "x.tar.gz", &dest).unwrap();
        assert_eq!(j.major, 25);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            assert_eq!(std::fs::metadata(dest.join("bin/java")).unwrap().permissions().mode() & 0o111, 0o111);
        }
    }

    #[test]
    fn refuses_escapes() {
        assert_eq!(strip_first(Path::new("top/a/b")), Some(PathBuf::from("a/b")));
        assert_eq!(strip_first(Path::new("top/../../x")), None);
        assert_eq!(strip_first(Path::new("top")), None);
    }

    /// A real download (about 50 MB): `cargo test -- --ignored real_download`.
    #[test]
    #[ignore]
    fn real_download() {
        let t = TempDir::new("java-real");
        let j = download_temurin(&t.path().join(DOWNLOAD_DIR), &mut |_| {}).unwrap();
        assert!(j.major >= 25);
        let out = std::process::Command::new(binary(&j.home, Os::current(), false)).arg("-version").output().unwrap();
        assert!(out.status.success());
    }
}
