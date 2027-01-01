//! How things fail, in the Java tool's two voices: a heresy (a mistake in how the tool was
//! used: "HERESY: ..."), or the heavens being silent (the files or the network said no).

use std::fmt;
use std::path::Path;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SilentKind {
    /// a folder that won't go (DirectoryNotEmptyException)
    NotEmpty,
    /// AccessDeniedException
    Denied,
    Other,
}

#[derive(Debug)]
pub enum Fail {
    Heresy(String),
    /// `explained` is what follows "The heavens are silent: "; `seed` what Java's getMessage() was.
    Silent { explained: String, seed: String, kind: SilentKind },
    /// Ctrl-C, or a child that was told to stop: exit code 130
    Interrupted,
    /// A Java part already said what went wrong (on this terminal): just leave with its exit code.
    Exit(i32),
}

pub type Res<T> = Result<T, Fail>;

pub fn heresy<T>(msg: impl Into<String>) -> Res<T> {
    Err(Fail::Heresy(msg.into()))
}

impl Fail {
    /// A plain IOException: its message as it is.
    pub fn io(msg: impl Into<String>) -> Fail {
        let m = msg.into();
        Fail::Silent { explained: m.clone(), seed: m, kind: SilentKind::Other }
    }

    /// A file system error about `path`, in words (Dust.explain).
    pub fn fs(e: &std::io::Error, path: &Path) -> Fail {
        Fail::fs2(e, path, None)
    }

    pub fn fs2(e: &std::io::Error, path: &Path, other: Option<&Path>) -> Fail {
        let file = path.display().to_string();
        let other = other.map(|o| format!(" -> {}", o.display())).unwrap_or_default();
        use std::io::ErrorKind as K;
        let (explained, kind) = match e.kind() {
            K::NotFound => (format!("no such file: {file}{other}"), SilentKind::Other),
            K::PermissionDenied => (
                format!("access denied: {file}{other}. Is it open in another program, or in a folder you can't write to?"),
                SilentKind::Denied,
            ),
            K::DirectoryNotEmpty => (
                format!(
                    "couldn't delete a folder, something still has files open in it: {file}. OneDrive, an antivirus, an Explorer window or a running game? Close it and pray again."
                ),
                SilentKind::NotEmpty,
            ),
            _ => (format!("FileSystemException: {file}{other} ({})", reason(e)), SilentKind::Other),
        };
        Fail::Silent { explained, seed: file, kind }
    }
}

/// The OS's words for an error, without Rust's " (os error N)".
pub fn reason(e: &std::io::Error) -> String {
    let s = e.to_string();
    match s.find(" (os error") {
        Some(i) => s[..i].to_string(),
        None => s,
    }
}

impl fmt::Display for Fail {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Fail::Heresy(m) => write!(f, "HERESY: {m}"),
            Fail::Silent { explained, .. } => write!(f, "The heavens are silent: {explained}"),
            Fail::Interrupted => f.write_str("interrupted"),
            Fail::Exit(c) => write!(f, "exit code {c}"),
        }
    }
}

/// `?` on an io::Result with the path it was about.
pub trait At<T> {
    fn at(self, path: &Path) -> Res<T>;
}

impl<T> At<T> for std::io::Result<T> {
    fn at(self, path: &Path) -> Res<T> {
        self.map_err(|e| Fail::fs(&e, path))
    }
}
