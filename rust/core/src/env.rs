//! Where things are, per OS, as the Java tool computes them; and its `-D` properties, which the
//! native tool reads from the same places a JVM would: `JDK_JAVA_OPTIONS` and `JAVA_TOOL_OPTIONS`
//! (so `JDK_JAVA_OPTIONS=-Dmiracle.remarks=false miracle ...` works with both tools).

use std::path::PathBuf;

/// The OS as Java's `os.name` sorts it (Mojang's rule names: windows, osx, linux).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Os {
    Windows,
    Mac,
    Linux,
}

impl Os {
    pub fn current() -> Os {
        if cfg!(windows) {
            Os::Windows
        } else if cfg!(target_os = "macos") {
            Os::Mac
        } else {
            Os::Linux
        }
    }

    /// Mojang's name for it, in version json rules.
    pub fn mojang(self) -> &'static str {
        match self {
            Os::Windows => "windows",
            Os::Mac => "osx",
            Os::Linux => "linux",
        }
    }

    /// Adoptium's name for it.
    pub fn adoptium(self) -> &'static str {
        match self {
            Os::Windows => "windows",
            Os::Mac => "mac",
            Os::Linux => "linux",
        }
    }

    pub fn exe(self, name: &str) -> String {
        if self == Os::Windows {
            format!("{name}.exe")
        } else {
            name.to_string()
        }
    }

    /// `File.pathSeparator`.
    pub fn path_separator(self) -> &'static str {
        if self == Os::Windows {
            ";"
        } else {
            ":"
        }
    }
}

/// Java's `os.arch`: amd64, aarch64, x86, ...
pub fn os_arch() -> &'static str {
    match std::env::consts::ARCH {
        "x86_64" => "amd64",
        "aarch64" => "aarch64",
        "x86" => "x86",
        "arm" => "arm",
        other => other,
    }
}

/// An environment variable, as `System.getenv` would have it.
pub fn var(name: &str) -> Option<String> {
    std::env::var(name).ok()
}

/// A lookup of environment variables: the real one, or a table in tests.
pub type Env<'a> = &'a dyn Fn(&str) -> Option<String>;

pub fn real_env(name: &str) -> Option<String> {
    var(name)
}

/// `user.home`: HOME on Unix; on Windows the profile folder (USERPROFILE, else HOMEDRIVE+HOMEPATH).
pub fn user_home_in(os: Os, env: Env) -> PathBuf {
    let nonempty = |n: &str| env(n).filter(|v| !v.is_empty());
    match os {
        Os::Windows => nonempty("USERPROFILE")
            .or_else(|| Some(format!("{}{}", nonempty("HOMEDRIVE")?, nonempty("HOMEPATH")?)))
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("C:\\Users\\Default")),
        _ => nonempty("HOME").map(PathBuf::from).unwrap_or_else(|| PathBuf::from("/")),
    }
}

pub fn user_home() -> PathBuf {
    user_home_in(Os::current(), &real_env)
}

/// MIRACLE_HOME, else `<user.home>/.cache/miracle` (on every OS, as the Java tool has it).
pub fn miracle_home_in(os: Os, env: Env) -> PathBuf {
    match env("MIRACLE_HOME") {
        Some(h) => PathBuf::from(h),
        None => user_home_in(os, env).join(".cache").join("miracle"),
    }
}

pub fn miracle_home() -> PathBuf {
    miracle_home_in(Os::current(), &real_env)
}

/// A `-D` property: the last `-Dname=value` in JDK_JAVA_OPTIONS or JAVA_TOOL_OPTIONS
/// (JDK_JAVA_OPTIONS wins, as the java launcher applies it after the tool options).
pub fn prop(name: &str) -> Option<String> {
    prop_in(name, &real_env)
}

pub fn prop_in(name: &str, env: Env) -> Option<String> {
    let mut found = None;
    for var in ["JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"] {
        if let Some(opts) = env(var) {
            for token in split_options(&opts) {
                if let Some(rest) = token.strip_prefix("-D") {
                    match rest.split_once('=') {
                        Some((k, v)) if k == name => found = Some(v.to_string()),
                        None if rest == name => found = Some(String::new()),
                        _ => {}
                    }
                }
            }
        }
    }
    found
}

/// Words split at blanks, quotes ("..." or '...') keeping blanks together, as the launcher does.
pub fn split_options(s: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut quote: Option<char> = None;
    let mut any = false;
    for c in s.chars() {
        match quote {
            Some(q) if c == q => quote = None,
            Some(_) => cur.push(c),
            None if c == '"' || c == '\'' => {
                quote = Some(c);
                any = true;
            }
            None if c.is_whitespace() => {
                if any || !cur.is_empty() {
                    out.push(std::mem::take(&mut cur));
                    any = false;
                }
            }
            None => cur.push(c),
        }
    }
    if any || !cur.is_empty() {
        out.push(cur);
    }
    out
}

/// `Boolean.getBoolean(name)`: the property is "true", any case.
pub fn prop_true(name: &str) -> bool {
    prop(name).is_some_and(|v| v.eq_ignore_ascii_case("true"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    fn env(pairs: &[(&str, &str)]) -> impl Fn(&str) -> Option<String> {
        let m: HashMap<String, String> = pairs.iter().map(|(k, v)| (k.to_string(), v.to_string())).collect();
        move |k: &str| m.get(k).cloned()
    }

    #[test]
    fn homes_per_os() {
        let e = env(&[("HOME", "/home/ann")]);
        assert_eq!(miracle_home_in(Os::Linux, &e), PathBuf::from("/home/ann/.cache/miracle"));
        let w = env(&[("USERPROFILE", "C:\\Users\\Ann"), ("APPDATA", "C:\\Users\\Ann\\AppData\\Roaming")]);
        assert_eq!(user_home_in(Os::Windows, &w), PathBuf::from("C:\\Users\\Ann"));
        assert_eq!(
            miracle_home_in(Os::Windows, &w).to_string_lossy().replace('/', "\\"),
            "C:\\Users\\Ann\\.cache\\miracle"
        );
        let hp = env(&[("HOMEDRIVE", "D:"), ("HOMEPATH", "\\Users\\Bo")]);
        assert_eq!(user_home_in(Os::Windows, &hp), PathBuf::from("D:\\Users\\Bo"));
        let mh = env(&[("MIRACLE_HOME", "/tmp/x"), ("HOME", "/home/ann")]);
        assert_eq!(miracle_home_in(Os::Mac, &mh), PathBuf::from("/tmp/x"));
    }

    #[test]
    fn properties_from_java_options() {
        let e = env(&[("JDK_JAVA_OPTIONS", "-Xmx1G -Dmiracle.remarks=false \"-Dmiracle.java=C:\\Program Files\\Java\" -Dmiracle.flag")]);
        assert_eq!(prop_in("miracle.remarks", &e).as_deref(), Some("false"));
        assert_eq!(prop_in("miracle.java", &e).as_deref(), Some("C:\\Program Files\\Java"));
        assert_eq!(prop_in("miracle.flag", &e).as_deref(), Some(""));
        assert_eq!(prop_in("miracle.none", &e), None);
        let both = env(&[("JAVA_TOOL_OPTIONS", "-Da=tool"), ("JDK_JAVA_OPTIONS", "-Da=jdk")]);
        assert_eq!(prop_in("a", &both).as_deref(), Some("jdk"));
    }

    #[test]
    fn os_names() {
        assert_eq!(Os::Windows.exe("java"), "java.exe");
        assert_eq!(Os::Linux.exe("java"), "java");
        assert_eq!(Os::Windows.path_separator(), ";");
        assert_eq!(Os::Mac.mojang(), "osx");
        assert_eq!(Os::Mac.adoptium(), "mac");
    }
}
