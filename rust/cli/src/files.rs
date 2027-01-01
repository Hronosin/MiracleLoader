//! Paths and files the way the Java tool printed and walked them.

use std::path::{Component, Path, PathBuf};

use miracle_core::env::Os;
use miracle_core::error::{At, Res};

/// Paths joined with `File.pathSeparator`.
pub fn classpath(cp: &[PathBuf]) -> String {
    cp.iter().map(|p| p.display().to_string()).collect::<Vec<_>>().join(Os::current().path_separator())
}

/// `Path.normalize()`: . and .. taken out, lexically.
pub fn normalize(p: &Path) -> PathBuf {
    let mut out: Vec<Component> = Vec::new();
    for c in p.components() {
        match c {
            Component::CurDir => {}
            Component::ParentDir => match out.last() {
                Some(Component::Normal(_)) => {
                    out.pop();
                }
                Some(Component::RootDir) | Some(Component::Prefix(_)) => {}
                _ => out.push(c),
            },
            other => out.push(other),
        }
    }
    out.iter().collect()
}

/// `toAbsolutePath()`, against the current folder.
pub fn absolute(p: &Path) -> PathBuf {
    if p.is_absolute() {
        p.to_path_buf()
    } else {
        crate::cwd().join(p)
    }
}

/// `base.relativize(p)`, for paths that share a root; as a string with this OS's separators.
pub fn relativize(base: &Path, p: &Path) -> String {
    let b: Vec<Component> = base.components().collect();
    let q: Vec<Component> = p.components().collect();
    let mut i = 0;
    while i < b.len() && i < q.len() && b[i] == q[i] {
        i += 1;
    }
    let mut out = PathBuf::new();
    for _ in i..b.len() {
        out.push("..");
    }
    for c in &q[i..] {
        out.push(c.as_os_str());
    }
    out.display().to_string()
}

/// Every file and folder under `root` (root first), as Files.walk finds them.
pub fn walk(root: &Path) -> Res<Vec<PathBuf>> {
    let mut out = vec![root.to_path_buf()];
    let mut i = 0;
    while i < out.len() {
        let p = out[i].clone();
        let meta = std::fs::symlink_metadata(&p).at(&p)?;
        if meta.is_dir() {
            let mut kids: Vec<PathBuf> = std::fs::read_dir(&p).at(&p)?.filter_map(|e| e.ok().map(|e| e.path())).collect();
            kids.sort();
            out.extend(kids);
        }
        i += 1;
    }
    Ok(out)
}

/// Every regular file under `dir`, sorted by path.
pub fn files_under(dir: &Path) -> Res<Vec<PathBuf>> {
    let mut v: Vec<PathBuf> = walk(dir)?.into_iter().filter(|p| p.is_file()).collect();
    sort_paths(&mut v);
    Ok(v)
}

/// Sorted as Java sorts Paths on this OS: by their text (not component by component).
pub fn sort_paths(v: &mut [PathBuf]) {
    v.sort_by(|a, b| a.as_os_str().cmp(b.as_os_str()));
}

/// The folder's entries, sorted.
pub fn list(dir: &Path) -> Res<Vec<PathBuf>> {
    let mut v: Vec<PathBuf> = std::fs::read_dir(dir).at(dir)?.filter_map(|e| e.ok().map(|e| e.path())).collect();
    v.sort();
    Ok(v)
}

pub fn name(p: &Path) -> String {
    p.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default()
}

pub fn write(p: &Path, text: &str) -> Res<()> {
    if let Some(parent) = p.parent() {
        std::fs::create_dir_all(parent).at(parent)?;
    }
    std::fs::write(p, text).at(p)
}

pub fn read(p: &Path) -> Res<String> {
    std::fs::read_to_string(p).at(p)
}

pub fn copy(from: &Path, to: &Path) -> Res<()> {
    std::fs::copy(from, to).map(|_| ()).map_err(|e| miracle_core::error::Fail::fs2(&e, from, Some(to)))
}

/// The total size of the regular files under `dir`; 0 if it isn't there.
pub fn size(dir: &Path) -> Res<u64> {
    if !dir.exists() {
        return Ok(0);
    }
    let mut sum = 0;
    for f in walk(dir)? {
        if f.is_file() {
            sum += std::fs::metadata(&f).at(&f)?.len();
        }
    }
    Ok(sum)
}

/// 1.2 MB, as the Java tool says it.
pub fn human(bytes: u64) -> String {
    if bytes < 1024 {
        return format!("{bytes} B");
    }
    let units = ["KB", "MB", "GB", "TB"];
    let mut v = bytes as f64;
    let mut u: i32 = -1;
    while v >= 1024.0 && u < units.len() as i32 - 1 {
        v /= 1024.0;
        u += 1;
    }
    format!("{} {}", java_fixed1(v), units[u as usize])
}

/// `String.format("%.1f", v)`: HALF_UP on the decimal value, as Java's Formatter rounds.
pub fn java_fixed1(v: f64) -> String {
    // Java formats the exact binary value's decimal expansion with HALF_UP; Rust's {:.1} rounds
    // half to even on the same exact value, so they differ only on exact ties (x.x5 exactly).
    let s = format!("{v:.20}");
    let (int, frac) = s.split_once('.').unwrap();
    let first = frac.as_bytes()[0] - b'0';
    let rest_tie = frac.as_bytes()[1] == b'5' && frac[2..].bytes().all(|b| b == b'0');
    if rest_tie {
        // exactly x.y5: round up
        let t = (int.parse::<u64>().unwrap() * 10 + first as u64) + 1;
        return format!("{}.{}", t / 10, t % 10);
    }
    format!("{v:.1}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sizes() {
        assert_eq!(human(10), "10 B");
        assert_eq!(human(1536), "1.5 KB");
        assert_eq!(human(1024 * 1024 * 3), "3.0 MB");
        assert_eq!(java_fixed1(0.25), "0.3");
        assert_eq!(java_fixed1(2.44), "2.4");
    }

    #[test]
    fn paths() {
        assert_eq!(normalize(Path::new("/a/./b/../c")), PathBuf::from("/a/c"));
        assert_eq!(relativize(Path::new("/p"), Path::new("/p/run/x")), Path::new("run").join("x").display().to_string());
        assert_eq!(relativize(Path::new("/p/a"), Path::new("/p/b")), Path::new("..").join("b").display().to_string());
    }
}
