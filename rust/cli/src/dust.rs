//! Dust to dust: deleting folders in a way Windows puts up with. A folder is first renamed aside
//! (`<name>.old-<hex>`), which works at once, then deleted with a little patience; what something
//! still holds is left for the next wipe, which sweeps earlier leftovers first.

use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use miracle_core::error::{Fail, Res};

const ASIDE: &str = ".old-";

/// Removes `dir` and everything in it; afterwards `dir` doesn't exist.
pub fn wipe(dir: &Path) -> Res<()> {
    sweep(dir);
    if std::fs::symlink_metadata(dir).is_err() {
        return Ok(());
    }
    let nanos = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_nanos()).unwrap_or(0) as u64;
    let aside = dir.with_file_name(format!("{}{ASIDE}{:x}", crate::files::name(dir), nanos));
    if std::fs::rename(dir, &aside).is_err() {
        return delete(dir, true); // no way around it: in place, and a failure is an error
    }
    delete(&aside, false)
}

fn sweep(dir: &Path) {
    let abs = crate::files::absolute(dir);
    let Some(parent) = abs.parent() else { return };
    let prefix = format!("{}{ASIDE}", crate::files::name(dir));
    let Ok(rd) = std::fs::read_dir(parent) else { return };
    for e in rd.flatten() {
        if e.file_name().to_string_lossy().starts_with(&prefix) {
            let _ = delete(&e.path(), false);
        }
    }
}

fn delete(root: &Path, must_succeed: bool) -> Res<()> {
    let all: Vec<PathBuf> = match crate::files::walk(root) {
        Ok(mut v) => {
            v.sort();
            v.reverse();
            v
        }
        Err(_) if std::fs::symlink_metadata(root).is_err() => return Ok(()),
        Err(e) => return Err(e),
    };
    for p in all {
        if let Err(e) = delete_patiently(&p) {
            if must_succeed {
                return Err(Fail::fs(&e, &p));
            }
            return Ok(()); // left for the next sweep
        }
    }
    Ok(())
}

/// Retries for up to about three seconds while Windows finishes letting go.
fn delete_patiently(p: &Path) -> std::io::Result<()> {
    let mut made_writable = false;
    let mut attempt = 1u64;
    loop {
        let r = match std::fs::symlink_metadata(p) {
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(()),
            Err(e) => Err(e),
            Ok(m) if m.is_dir() => std::fs::remove_dir(p),
            Ok(_) => std::fs::remove_file(p),
        };
        match r {
            Ok(()) => return Ok(()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(()),
            Err(e) if e.kind() == std::io::ErrorKind::PermissionDenied && !made_writable => {
                made_writable = true;
                if let Ok(m) = std::fs::metadata(p) {
                    let mut perm = m.permissions();
                    if perm.readonly() {
                        #[allow(clippy::permissions_set_readonly_false)]
                        perm.set_readonly(false); // read-only files can't be deleted on Windows
                        if std::fs::set_permissions(p, perm).is_ok() {
                            continue;
                        }
                    }
                }
                if attempt >= 12 {
                    return Err(e);
                }
            }
            Err(e) if matches!(e.kind(), std::io::ErrorKind::PermissionDenied | std::io::ErrorKind::DirectoryNotEmpty) => {
                if attempt >= 12 {
                    return Err(e);
                }
            }
            Err(e) => return Err(e),
        }
        std::thread::sleep(Duration::from_millis(25 * attempt));
        attempt += 1;
    }
}
