//! The commit this binary was built from, and on Windows the file's properties (version, commit).

include!("../buildinfo.rs");

fn main() {
    let commit = commit();
    println!("cargo:rustc-env=MIRACLE_COMMIT={commit}");
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let version = std::env::var("CARGO_PKG_VERSION").unwrap();
        let out = std::path::PathBuf::from(std::env::var("OUT_DIR").unwrap());
        let rc = out.join("miracle.rc");
        std::fs::write(&rc, version_rc(&version, &commit, "MiracleToolChain (miracle)", "miracle.exe", "")).unwrap();
        embed_resource::compile(&rc, embed_resource::NONE).manifest_optional().unwrap();
    }
}
