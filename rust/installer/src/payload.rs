//! What gets installed: the loader jar and the optional libraries, either the ones built into the
//! installer (feature `embed`) or jars read from a folder (the toolchain's, or a checkout's build/).

use crate::error::{fs, Result};
use std::borrow::Cow;
use std::path::Path;

/// The loader version this installer was built with.
pub const VERSION: &str = env!("MIRACLE_VERSION");

/// The Git commit this installer was built from (`+dirty` if the tree had changes), also in the
/// exe's properties on Windows.
pub const COMMIT: &str = env!("MIRACLE_COMMIT");

/// This program's own SHA-256, as the release page and its SHA256SUMS list it: read from the file
/// it runs from, once. None when that file can't be read.
pub fn own_sha256() -> Option<&'static str> {
    static HASH: std::sync::OnceLock<Option<String>> = std::sync::OnceLock::new();
    HASH.get_or_init(|| {
        let exe = std::env::current_exe().ok()?;
        let bytes = std::fs::read(exe).ok()?;
        Some(crate::java::sha256_hex(&bytes))
    })
    .as_deref()
}

#[derive(Clone)]
pub struct Payload {
    pub version: String,
    pub loader: Cow<'static, [u8]>,
    pub toolchain: Option<Cow<'static, [u8]>>,
    pub horizon: Option<Cow<'static, [u8]>>,
    pub opwgb: Option<Cow<'static, [u8]>>,
    pub embroidery: Option<Cow<'static, [u8]>>,
}

/// The optional libraries, as the user picked them.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Extras {
    pub toolchain: bool,
    pub horizon: bool,
    pub fabric: bool,
}

impl Default for Extras {
    /// What `consecrate` does: the library, nothing else.
    fn default() -> Extras {
        Extras { toolchain: true, horizon: false, fabric: false }
    }
}

#[cfg(feature = "embed")]
mod embedded {
    include!(concat!(env!("OUT_DIR"), "/payload.rs"));
}

impl Payload {
    #[cfg(feature = "embed")]
    pub fn embedded() -> Payload {
        Payload {
            version: VERSION.to_string(),
            loader: Cow::Borrowed(embedded::LOADER),
            toolchain: Some(Cow::Borrowed(embedded::TOOLCHAIN)),
            horizon: Some(Cow::Borrowed(embedded::HORIZON)),
            opwgb: Some(Cow::Borrowed(embedded::OPWGB)),
            embroidery: Some(Cow::Borrowed(embedded::EMBROIDERY)),
        }
    }

    /// `miracle-loader.jar` and whichever of the libraries sit next to it.
    pub fn from_dir(dir: &Path, version: &str) -> Result<Payload> {
        let opt = |name: &str| -> Option<Cow<'static, [u8]>> { std::fs::read(dir.join(name)).ok().map(Cow::Owned) };
        Ok(Payload {
            version: version.to_string(),
            loader: Cow::Owned(fs::read(&dir.join("miracle-loader.jar"))?),
            toolchain: opt("miracle-toolchain.jar"),
            horizon: opt("event-horizon.jar"),
            opwgb: opt("opwgb.jar"),
            embroidery: opt("miracle-embroidery.jar"),
        })
    }

    /// The mods to copy for these extras: (file name, bytes), those present in the payload.
    pub fn mods(&self, extras: Extras) -> Vec<(&'static str, &[u8])> {
        [
            (extras.toolchain, "miracle-toolchain.jar", &self.toolchain),
            (extras.horizon, "event-horizon.jar", &self.horizon),
            (extras.fabric, "opwgb.jar", &self.opwgb),
            (extras.fabric, "miracle-embroidery.jar", &self.embroidery),
        ]
        .into_iter()
        .filter_map(|(on, name, b)| if on { b.as_deref().map(|b| (name, b)) } else { None })
        .collect()
    }

    /// The mods for these extras that run on this Minecraft version, and those that don't (with the
    /// oldest version each runs on).
    pub fn mods_for(&self, extras: Extras, minecraft: &str) -> (Vec<(&'static str, &[u8])>, Vec<(&'static str, &'static str)>) {
        let (mut ok, mut skipped) = (Vec::new(), Vec::new());
        for (name, bytes) in self.mods(extras) {
            let floor = floor(name);
            if crate::versions::is_release(minecraft) && crate::versions::compare(minecraft, floor).is_lt() {
                skipped.push((name, floor));
            } else {
                ok.push((name, bytes));
            }
        }
        (ok, skipped)
    }
}

/// The oldest Minecraft each library runs on: MiracleToolChain and Event Horizon are baked for
/// 1.21.11 too; Miracle Embroidery (Fabric API) is made for 26.3 and newer, and OPWGB is no use without it.
pub fn floor(mod_file: &str) -> &'static str {
    match mod_file {
        "opwgb.jar" | "miracle-embroidery.jar" => FABRIC_FLOOR,
        _ => crate::versions::LIBRARY_FLOOR,
    }
}

pub const FABRIC_FLOOR: &str = "26.3";

/// Every mod file the installer may put into a mods folder (so uninstall knows them).
pub const MOD_FILES: &[&str] = &["miracle-toolchain.jar", "event-horizon.jar", "opwgb.jar", "miracle-embroidery.jar"];
