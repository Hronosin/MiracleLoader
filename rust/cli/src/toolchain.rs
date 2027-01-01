//! The toolchain's own jars (MiracleLoader, the library, Event Horizon, Embroidery, the Java
//! tool), found next to this binary as the Java tool finds them next to miracle.jar: in the
//! release zip they sit beside it; in a checkout the binary is build/miracle-cli/<target>/miracle
//! and they're two folders up, in build/. Each can be pointed at: -Dmiracle.loaderJar (in
//! JDK_JAVA_OPTIONS) or MIRACLE_LOADER_JAR, and so on.

use std::path::{Path, PathBuf};

use miracle_core::env;
use miracle_core::error::{Fail, Res};
use miracle_core::java::{self, Java};

/// This binary.
pub fn self_exe() -> PathBuf {
    std::env::current_exe()
        .ok()
        .and_then(|p| std::fs::canonicalize(&p).ok().map(|c| plain(&c)).or(Some(p)))
        .unwrap_or_else(|| PathBuf::from("miracle"))
}

/// Windows' canonical paths are verbatim (`\\?\C:\...`): Java, and people, expect `C:\...`.
pub fn plain(p: &Path) -> PathBuf {
    let s = p.to_string_lossy();
    if let Some(rest) = s.strip_prefix(r"\\?\UNC\") {
        return PathBuf::from(format!(r"\\{rest}"));
    }
    match s.strip_prefix(r"\\?\") {
        Some(rest) if rest.as_bytes().get(1) == Some(&b':') => PathBuf::from(rest),
        _ => p.to_path_buf(),
    }
}

/// Where the jars are: MIRACLE_JARS, else next to the binary, else two folders up (a checkout's build/).
pub fn jar_dir() -> PathBuf {
    if let Some(d) = env::var("MIRACLE_JARS").filter(|d| !d.is_empty()) {
        return PathBuf::from(d);
    }
    let exe = self_exe();
    let here = exe.parent().map(Path::to_path_buf).unwrap_or_default();
    jar_dir_from(&here)
}

pub fn jar_dir_from(here: &Path) -> PathBuf {
    let has = |d: &Path| d.join("miracle-loader.jar").is_file() || d.join("miracle.jar").is_file();
    if has(here) {
        return here.to_path_buf();
    }
    if let Some(up) = here.parent().and_then(Path::parent) {
        if has(up) {
            return up.to_path_buf();
        }
    }
    here.to_path_buf()
}

fn sibling(file: &str, property: &str, var: &str, missing: &str) -> Res<PathBuf> {
    let jar = match env::prop(property).or_else(|| env::var(var)) {
        Some(p) => PathBuf::from(p),
        None => jar_dir().join(file),
    };
    if !jar.is_file() {
        return Err(Fail::Heresy(missing.replacen("%s", &jar.display().to_string(), 1)));
    }
    Ok(crate::files::absolute(&jar))
}

pub fn loader_jar() -> Res<PathBuf> {
    sibling("miracle-loader.jar", "miracle.loaderJar", "MIRACLE_LOADER_JAR", "MiracleLoader not found at %s (set -Dmiracle.loaderJar=...)")
}

pub fn toolchain_jar() -> Res<PathBuf> {
    sibling(
        "miracle-toolchain.jar",
        "miracle.toolchainJar",
        "MIRACLE_TOOLCHAIN_JAR",
        "The MiracleToolChain library isn't at %s. It comes in the release zip; in a checkout, ./build.sh builds it once it can find a Minecraft 26.x (run 'miracle pray client' in any project once, or set MC_JAR). Or point -Dmiracle.toolchainJar=... at it.",
    )
}

pub fn horizon_jar(experimental: bool) -> Res<PathBuf> {
    if experimental {
        return sibling(
            "event-horizon-experimental.jar",
            "miracle.horizonExperimentalJar",
            "MIRACLE_HORIZON_EXPERIMENTAL_JAR",
            "Event Horizon's experimental channel isn't at %s. It comes in the release zip; in a checkout, ./build.sh builds it along with the stable one. Or point -Dmiracle.horizonExperimentalJar=... at it.",
        );
    }
    sibling(
        "event-horizon.jar",
        "miracle.horizonJar",
        "MIRACLE_HORIZON_JAR",
        "Event Horizon Extension isn't at %s. It comes in the release zip; in a checkout, ./build.sh builds it along with the library. Or point -Dmiracle.horizonJar=... at it.",
    )
}

/// The Java tool's jar (its commands that are Java through and through run from it).
pub fn tool_jar() -> Res<PathBuf> {
    sibling(
        "miracle.jar",
        "miracle.toolJar",
        "MIRACLE_TOOL_JAR",
        "The Java half of the toolchain isn't at %s: it comes in the release zip, and ./build.sh makes it in a checkout. Or point MIRACLE_TOOL_JAR at it.",
    )
}

/// A Java 25 to run Java things with (the game, the baker, the Java tool): found, or fetched.
pub fn java(why: &str) -> Res<Java> {
    java::require(false, why)
}

/// A JDK 25 (javac too).
pub fn jdk(why: &str) -> Res<Java> {
    java::require(true, why)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn verbatim_paths_made_plain() {
        assert_eq!(plain(Path::new(r"\\?\C:\Tools\miracle.exe")), PathBuf::from(r"C:\Tools\miracle.exe"));
        assert_eq!(plain(Path::new(r"\\?\UNC\server\share\m.exe")), PathBuf::from(r"\\server\share\m.exe"));
        assert_eq!(plain(Path::new("/usr/bin/miracle")), PathBuf::from("/usr/bin/miracle"));
    }

    #[test]
    fn jars_beside_or_two_up() {
        let base = std::env::temp_dir().join(format!("miracle-jardir-{}", std::process::id()));
        let bin = base.join("build").join("miracle-cli").join("x86_64-pc-windows-gnu");
        std::fs::create_dir_all(&bin).unwrap();
        assert_eq!(jar_dir_from(&bin), bin);
        std::fs::write(base.join("build").join("miracle-loader.jar"), "").unwrap();
        assert_eq!(jar_dir_from(&bin), base.join("build"));
        std::fs::write(bin.join("miracle.jar"), "").unwrap();
        assert_eq!(jar_dir_from(&bin), bin);
        let _ = std::fs::remove_dir_all(&base);
    }
}
