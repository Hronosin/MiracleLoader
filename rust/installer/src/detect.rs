//! Finding the launchers: where each keeps its data on each OS. The paths are built from an
//! [`Env`], so Windows' are tested on Linux too.

use std::path::{Path, PathBuf};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Os {
    Windows,
    Linux,
    Mac,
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
}

/// What the paths depend on.
#[derive(Clone, Debug)]
pub struct Env {
    pub os: Os,
    pub home: PathBuf,
    /// Windows: %APPDATA% (Roaming).
    pub appdata: Option<PathBuf>,
    /// Windows: %LOCALAPPDATA%.
    pub local_appdata: Option<PathBuf>,
    /// Linux: $XDG_DATA_HOME.
    pub xdg_data_home: Option<PathBuf>,
    /// Windows: %ProgramFiles%, %ProgramFiles(x86)%.
    pub program_files: Vec<PathBuf>,
}

impl Env {
    pub fn current() -> Env {
        let var = |n: &str| std::env::var_os(n).filter(|v| !v.is_empty()).map(PathBuf::from);
        let os = Os::current();
        let home = if os == Os::Windows { var("USERPROFILE") } else { var("HOME") }
            .or_else(|| var("HOME"))
            .unwrap_or_else(|| PathBuf::from("."));
        Env {
            os,
            appdata: var("APPDATA"),
            local_appdata: var("LOCALAPPDATA"),
            xdg_data_home: var("XDG_DATA_HOME"),
            program_files: ["ProgramFiles", "ProgramFiles(x86)", "ProgramW6432"].iter().filter_map(|n| var(n)).collect(),
            home,
        }
    }

    pub fn appdata(&self) -> PathBuf {
        self.appdata.clone().unwrap_or_else(|| self.home.join("AppData").join("Roaming"))
    }

    pub fn local_appdata(&self) -> PathBuf {
        self.local_appdata.clone().unwrap_or_else(|| self.home.join("AppData").join("Local"))
    }

    pub fn xdg_data_home(&self) -> PathBuf {
        self.xdg_data_home.clone().unwrap_or_else(|| self.home.join(".local").join("share"))
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub enum Kind {
    Prism,
    MultiMC,
    /// The official Minecraft Launcher's .minecraft, and launchers that read it (TLauncher...).
    Official,
}

impl Kind {
    pub fn key(self) -> &'static str {
        match self {
            Kind::Prism => "prism",
            Kind::MultiMC => "multimc",
            Kind::Official => "official",
        }
    }

    pub fn from_key(s: &str) -> Option<Kind> {
        match s.to_ascii_lowercase().as_str() {
            "prism" | "prismlauncher" => Some(Kind::Prism),
            "multimc" | "mmc" => Some(Kind::MultiMC),
            "official" | "minecraft" | "vanilla" | "mojang" => Some(Kind::Official),
            _ => None,
        }
    }

    pub fn msg_key(self) -> &'static str {
        match self {
            Kind::Prism => "kind.prism",
            Kind::MultiMC => "kind.multimc",
            Kind::Official => "kind.official",
        }
    }

    /// Prism and MultiMC: instances with mmc-pack.json.
    pub fn is_mmc(self) -> bool {
        self != Kind::Official
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Launcher {
    pub kind: Kind,
    /// Prism/MultiMC: the data folder (the one with instances/). Official: .minecraft.
    pub root: PathBuf,
    /// Prism from Flathub: it sees only its own data folder, not the host's Javas.
    pub flatpak: bool,
}

/// Where each launcher may keep its data, in the order they're tried: (kind, folder, flatpak).
pub fn candidates(env: &Env) -> Vec<(Kind, PathBuf, bool)> {
    let h = &env.home;
    let mut out = Vec::new();
    match env.os {
        Os::Windows => {
            let appdata = env.appdata();
            let local = env.local_appdata();
            out.push((Kind::Prism, appdata.join("PrismLauncher"), false));
            out.push((Kind::Prism, h.join("scoop").join("persist").join("prismlauncher"), false));
            // A portable Prism next to its program (the installer's default folder, or unpacked there).
            out.push((Kind::Prism, local.join("Programs").join("PrismLauncher"), false));
            // MultiMC is portable: it lives wherever it was unpacked. The usual places.
            for base in [h.clone(), h.join("Desktop"), h.join("Downloads"), h.join("Documents"), local.clone(), appdata.clone()] {
                out.push((Kind::MultiMC, base.join("MultiMC"), false));
            }
            out.push((Kind::MultiMC, PathBuf::from("C:\\MultiMC"), false));
            out.push((Kind::MultiMC, h.join("scoop").join("apps").join("multimc").join("current"), false));
            out.push((Kind::Official, appdata.join(".minecraft"), false));
        }
        Os::Linux => {
            let xdg = env.xdg_data_home();
            out.push((Kind::Prism, h.join(".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"), true));
            out.push((Kind::Prism, xdg.join("PrismLauncher"), false));
            out.push((Kind::MultiMC, xdg.join("multimc"), false));
            out.push((Kind::MultiMC, h.join("MultiMC"), false));
            out.push((Kind::MultiMC, h.join(".var/app/org.multimc.MultiMC/data/multimc"), true));
            out.push((Kind::Official, h.join(".minecraft"), false));
            out.push((Kind::Official, h.join(".var/app/com.mojang.Minecraft/.minecraft"), true));
        }
        Os::Mac => {
            let support = h.join("Library").join("Application Support");
            out.push((Kind::Prism, support.join("PrismLauncher"), false));
            out.push((Kind::MultiMC, support.join("MultiMC"), false));
            out.push((Kind::MultiMC, h.join("MultiMC"), false));
            out.push((Kind::Official, support.join("minecraft"), false));
        }
    }
    out
}

/// Whether a folder holds this launcher's data.
pub fn looks_like(kind: Kind, dir: &Path) -> bool {
    match kind {
        Kind::Prism | Kind::MultiMC => dir.join("instances").is_dir(),
        Kind::Official => dir.join("launcher_profiles.json").is_file() || dir.join("versions").is_dir(),
    }
}

/// The launchers found on this machine; `PRISM_DATA` adds a Prism folder as `consecrate` reads it.
pub fn detect(env: &Env) -> Vec<Launcher> {
    let mut out: Vec<Launcher> = Vec::new();
    let mut push = |l: Launcher| {
        let canon = std::fs::canonicalize(&l.root).unwrap_or_else(|_| l.root.clone());
        if !out.iter().any(|o| std::fs::canonicalize(&o.root).unwrap_or_else(|_| o.root.clone()) == canon) {
            out.push(l);
        }
    };
    if let Some(p) = std::env::var_os("PRISM_DATA").filter(|v| !v.is_empty()) {
        let root = PathBuf::from(p);
        if looks_like(Kind::Prism, &root) {
            push(Launcher { kind: Kind::Prism, root, flatpak: false });
        }
    }
    for (kind, root, flatpak) in candidates(env) {
        if looks_like(kind, &root) {
            push(Launcher { kind, root, flatpak });
        }
    }
    out
}

/// A folder the user picked: which launcher's is it? Accepts the data folder, the folder of a
/// portable launcher, an `instances` folder, and .minecraft.
pub fn identify(dir: &Path) -> Option<Launcher> {
    let dir =
        if dir.file_name().is_some_and(|n| n == "instances") && dir.parent().is_some() { dir.parent().unwrap() } else { dir };
    let has = |n: &str| dir.join(n).exists();
    let flatpak = dir.to_string_lossy().contains(".var/app/");
    if has("instances") {
        let kind = if has("multimc.cfg") || has("MultiMC.exe") || has("MultiMC") && !has("prismlauncher.cfg") {
            Kind::MultiMC
        } else {
            Kind::Prism
        };
        return Some(Launcher { kind, root: dir.to_path_buf(), flatpak });
    }
    if looks_like(Kind::Official, dir) {
        return Some(Launcher { kind: Kind::Official, root: dir.to_path_buf(), flatpak });
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    fn win() -> Env {
        Env {
            os: Os::Windows,
            home: PathBuf::from("C:\\Users\\Иван"),
            appdata: Some(PathBuf::from("C:\\Users\\Иван\\AppData\\Roaming")),
            local_appdata: Some(PathBuf::from("C:\\Users\\Иван\\AppData\\Local")),
            xdg_data_home: None,
            program_files: vec![PathBuf::from("C:\\Program Files")],
        }
    }

    fn s(p: &Path) -> String {
        // Paths for another OS are built on this one: compare with one separator.
        p.to_string_lossy().replace('\\', "/")
    }

    #[test]
    fn windows_places() {
        let c: Vec<(Kind, String)> = candidates(&win()).into_iter().map(|(k, p, _)| (k, s(&p))).collect();
        assert_eq!(c[0], (Kind::Prism, "C:/Users/Иван/AppData/Roaming/PrismLauncher".into()));
        assert!(c.contains(&(Kind::Prism, "C:/Users/Иван/scoop/persist/prismlauncher".into())));
        assert!(c.contains(&(Kind::Prism, "C:/Users/Иван/AppData/Local/Programs/PrismLauncher".into())));
        assert!(c.contains(&(Kind::MultiMC, "C:/Users/Иван/Desktop/MultiMC".into())));
        assert!(c.contains(&(Kind::MultiMC, "C:/MultiMC".into())));
        assert_eq!(c.last().unwrap(), &(Kind::Official, "C:/Users/Иван/AppData/Roaming/.minecraft".into()));
    }

    #[test]
    fn windows_without_appdata() {
        let mut e = win();
        e.appdata = None;
        assert_eq!(s(&e.appdata()), "C:/Users/Иван/AppData/Roaming");
    }

    #[test]
    fn linux_places() {
        let e = Env {
            os: Os::Linux,
            home: "/home/u".into(),
            appdata: None,
            local_appdata: None,
            xdg_data_home: None,
            program_files: vec![],
        };
        let c = candidates(&e);
        assert_eq!(
            c[0],
            (Kind::Prism, PathBuf::from("/home/u/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"), true)
        );
        assert_eq!(c[1], (Kind::Prism, PathBuf::from("/home/u/.local/share/PrismLauncher"), false));
        assert!(c.contains(&(Kind::MultiMC, PathBuf::from("/home/u/.local/share/multimc"), false)));
        assert!(c.contains(&(Kind::Official, PathBuf::from("/home/u/.minecraft"), false)));
    }

    #[test]
    fn identify_folders() {
        let t = crate::testutil::TempDir::new("identify");
        let prism = t.path().join("Prism");
        std::fs::create_dir_all(prism.join("instances")).unwrap();
        std::fs::write(prism.join("prismlauncher.cfg"), "").unwrap();
        assert_eq!(identify(&prism).unwrap().kind, Kind::Prism);
        assert_eq!(identify(&prism.join("instances")).unwrap().root, prism);
        let mmc = t.path().join("MultiMC");
        std::fs::create_dir_all(mmc.join("instances")).unwrap();
        std::fs::write(mmc.join("multimc.cfg"), "").unwrap();
        assert_eq!(identify(&mmc).unwrap().kind, Kind::MultiMC);
        let mc = t.path().join(".minecraft");
        std::fs::create_dir_all(&mc).unwrap();
        std::fs::write(mc.join("launcher_profiles.json"), "{}").unwrap();
        assert_eq!(identify(&mc).unwrap().kind, Kind::Official);
        assert!(identify(t.path()).is_none());
    }
}
