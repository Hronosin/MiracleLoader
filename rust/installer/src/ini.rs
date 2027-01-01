//! The `key=value` files Prism Launcher and MultiMC keep settings in (`instance.cfg`,
//! `prismlauncher.cfg`, `multimc.cfg`). Edited line by line: every other line stays as it was.

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Ini {
    lines: Vec<String>,
    crlf: bool,
}

impl Ini {
    pub fn parse(text: &str) -> Ini {
        let crlf = text.contains("\r\n");
        let lines = text.lines().map(|l| l.trim_end_matches('\r').to_string()).collect();
        Ini { lines, crlf }
    }

    pub fn get(&self, key: &str) -> Option<String> {
        self.lines.iter().find_map(|l| {
            let (k, v) = l.split_once('=')?;
            (k.trim() == key).then(|| unquote(v.trim()))
        })
    }

    /// The value as written, quotes and all (to put it back exactly).
    pub fn get_raw(&self, key: &str) -> Option<String> {
        self.lines.iter().find_map(|l| {
            let (k, v) = l.split_once('=')?;
            (k.trim() == key).then(|| v.to_string())
        })
    }

    pub fn set_raw(&mut self, key: &str, raw: &str) {
        self.set(key, raw)
    }

    pub fn get_bool(&self, key: &str) -> Option<bool> {
        self.get(key).map(|v| v.eq_ignore_ascii_case("true"))
    }

    /// Replaces the key's line, or adds one at the end.
    pub fn set(&mut self, key: &str, value: &str) {
        let line = format!("{key}={value}");
        match self.index(key) {
            Some(i) => self.lines[i] = line,
            None => {
                // After the last non-empty line, so a trailing blank line stays trailing.
                let at = self.lines.iter().rposition(|l| !l.trim().is_empty()).map(|i| i + 1).unwrap_or(0);
                self.lines.insert(at, line);
            }
        }
    }

    pub fn remove(&mut self, key: &str) {
        if let Some(i) = self.index(key) {
            self.lines.remove(i);
        }
    }

    fn index(&self, key: &str) -> Option<usize> {
        self.lines.iter().position(|l| l.split_once('=').is_some_and(|(k, _)| k.trim() == key))
    }

    pub fn write(&self) -> String {
        let nl = if self.crlf { "\r\n" } else { "\n" };
        let mut s = self.lines.join(nl);
        s.push_str(nl);
        s
    }
}

/// QSettings writes a value with special characters in quotes, with `\"` and `\\` inside.
fn unquote(v: &str) -> String {
    if v.len() >= 2 && v.starts_with('"') && v.ends_with('"') {
        v[1..v.len() - 1].replace("\\\"", "\"").replace("\\\\", "\\")
    } else {
        v.to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn edits_in_place() {
        let mut i = Ini::parse("[General]\nInstanceType=OneSix\nJavaPath=/a\nname=X\n");
        assert_eq!(i.get("JavaPath").as_deref(), Some("/a"));
        i.set("JavaPath", "/b");
        i.set("OverrideJavaLocation", "true");
        i.remove("name");
        assert_eq!(i.write(), "[General]\nInstanceType=OneSix\nJavaPath=/b\nOverrideJavaLocation=true\n");
        assert_eq!(i.get_bool("OverrideJavaLocation"), Some(true));
    }

    #[test]
    fn keeps_crlf_and_reads_quotes() {
        let i = Ini::parse("a=1\r\nJvmArgs=\"-Dx=\\\"y z\\\"\"\r\n");
        assert_eq!(i.get("JvmArgs").as_deref(), Some("-Dx=\"y z\""));
        assert_eq!(i.write(), "a=1\r\nJvmArgs=\"-Dx=\\\"y z\\\"\"\r\n");
    }
}
