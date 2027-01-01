//! Embeds the loader and the optional libraries from the repository's build/ (MIRACLE_BUILD_DIR to
//! use another), and on Windows the icon and the manifest.

use std::env;
use std::fs;
use std::path::PathBuf;

include!("../buildinfo.rs");

const JARS: &[(&str, &str)] = &[
    ("LOADER", "miracle-loader.jar"),
    ("TOOLCHAIN", "miracle-toolchain.jar"),
    ("HORIZON", "event-horizon.jar"),
    ("OPWGB", "opwgb.jar"),
    ("EMBROIDERY", "miracle-embroidery.jar"),
];

fn main() {
    let manifest = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap());
    let repo = manifest.join("../..");
    let out = PathBuf::from(env::var("OUT_DIR").unwrap());
    println!("cargo:rerun-if-env-changed=MIRACLE_BUILD_DIR");

    // The loader's version, as the Java toolchain states it.
    let miracle_java = repo.join("tools/cli/src/io/github/hronosin/miracle/cli/Miracle.java");
    println!("cargo:rerun-if-changed={}", miracle_java.display());
    let version = fs::read_to_string(&miracle_java)
        .ok()
        .and_then(|s| {
            let at = s.find("VERSION = \"")? + 11;
            Some(s[at..at + s[at..].find('"')?].to_string())
        })
        .unwrap_or_else(|| env::var("CARGO_PKG_VERSION").unwrap());
    println!("cargo:rustc-env=MIRACLE_VERSION={version}");
    let commit = commit();
    println!("cargo:rustc-env=MIRACLE_COMMIT={commit}");

    let mut code = String::new();
    if env::var_os("CARGO_FEATURE_EMBED").is_some() {
        let build = env::var("MIRACLE_BUILD_DIR").map(PathBuf::from).unwrap_or_else(|_| repo.join("build"));
        for (name, file) in JARS {
            let p = build.join(file);
            println!("cargo:rerun-if-changed={}", p.display());
            let p = fs::canonicalize(&p).unwrap_or_else(|_| {
                panic!("{} is missing: build the Java side first (./build.sh), or set MIRACLE_BUILD_DIR", p.display())
            });
            code.push_str(&format!("pub static {name}: &[u8] = include_bytes!({:?});\n", p.display().to_string()));
        }
    }
    fs::write(out.join("payload.rs"), code).unwrap();

    if env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        println!("cargo:rerun-if-changed=assets/installer.rc");
        println!("cargo:rerun-if-changed=assets/installer.manifest");
        println!("cargo:rerun-if-changed=assets/miracle.ico");
        // the icon and the manifest, and the version with the commit in the file's properties
        let abs = |f: &str| manifest.join("assets").join(f).display().to_string().replace('\\', "/");
        let rc = version_rc(
            &version,
            &commit,
            "Sacerdos Miraculi (Miracle Hub), MiracleLoader's installer",
            "miracle-hub.exe",
            &format!("#define RT_MANIFEST 24\n1 ICON \"{}\"\n1 RT_MANIFEST \"{}\"\n", abs("miracle.ico"), abs("installer.manifest")),
        );
        let rc_file = out.join("installer.rc");
        fs::write(&rc_file, rc).unwrap();
        embed_resource::compile(&rc_file, embed_resource::NONE).manifest_required().unwrap();
    }
}
