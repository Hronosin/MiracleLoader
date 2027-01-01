//! One error type: a message the user can read, in either language.

use crate::i18n::{Lang, Msg};
use crate::msg;
use std::fmt;
use std::path::Path;

#[derive(Debug, Clone)]
pub struct Error(pub Msg);

pub type Result<T> = std::result::Result<T, Error>;

impl Error {
    pub fn text(&self, lang: Lang) -> String {
        self.0.text(lang)
    }

    pub fn io(path: &Path, e: std::io::Error) -> Error {
        Error(msg!("e.io", path.display(), e))
    }
}

impl From<Msg> for Error {
    fn from(m: Msg) -> Error {
        Error(m)
    }
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        self.0.fmt(f)
    }
}

impl std::error::Error for Error {}

/// `io_err!(path)`: turns an io::Error into an [`Error`] naming the path.
pub trait IoContext<T> {
    fn at(self, path: &Path) -> Result<T>;
}

impl<T> IoContext<T> for std::io::Result<T> {
    fn at(self, path: &Path) -> Result<T> {
        self.map_err(|e| Error::io(path, e))
    }
}

/// Small file helpers that name the file when they fail.
pub mod fs {
    use super::{IoContext, Result};
    use std::path::Path;

    pub fn read(p: &Path) -> Result<Vec<u8>> {
        std::fs::read(p).at(p)
    }

    pub fn read_string(p: &Path) -> Result<String> {
        std::fs::read_to_string(p).at(p)
    }

    pub fn write(p: &Path, bytes: impl AsRef<[u8]>) -> Result<()> {
        if let Some(d) = p.parent() {
            std::fs::create_dir_all(d).at(d)?;
        }
        std::fs::write(p, bytes).at(p)
    }

    pub fn create_dir_all(p: &Path) -> Result<()> {
        std::fs::create_dir_all(p).at(p)
    }

    pub fn copy(from: &Path, to: &Path) -> Result<()> {
        std::fs::copy(from, to).map(|_| ()).at(to)
    }

    pub fn remove_file_if_exists(p: &Path) -> Result<bool> {
        match std::fs::remove_file(p) {
            Ok(()) => Ok(true),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(false),
            Err(e) => Err(super::Error::io(p, e)),
        }
    }

    pub fn remove_dir_all_if_exists(p: &Path) -> Result<bool> {
        match std::fs::remove_dir_all(p) {
            Ok(()) => Ok(true),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(false),
            Err(e) => Err(super::Error::io(p, e)),
        }
    }

    pub fn read_json(p: &Path) -> Result<serde_json::Value> {
        let text = read_string(p)?;
        crate::json::parse(&text).map_err(|e| super::Error(crate::msg!("e.json", p.display(), e)))
    }
}
