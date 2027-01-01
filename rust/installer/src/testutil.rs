//! Test folders under the crate's target/ (never the system's temp).

use std::path::{Path, PathBuf};

pub struct TempDir(PathBuf);

impl TempDir {
    pub fn new(name: &str) -> TempDir {
        let base = Path::new(env!("CARGO_MANIFEST_DIR")).join("../target/test-tmp");
        let p = base.join(format!("{name}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&p);
        std::fs::create_dir_all(&p).unwrap();
        TempDir(p)
    }

    pub fn path(&self) -> &Path {
        &self.0
    }
}

impl Drop for TempDir {
    fn drop(&mut self) {
        if std::env::var_os("MIRACLE_KEEP_TEST_TMP").is_none() {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }
}
