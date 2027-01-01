//! Is the launcher running? Prism Launcher and MultiMC rewrite an instance's files when they exit,
//! so installing while one runs would be undone. The same rule as `miracle consecrate`.

#[derive(Clone, Debug)]
pub struct Proc {
    pub pid: u32,
    /// The program's path (or just its name, on Windows).
    pub command: String,
    pub args: Vec<String>,
}

/// The last part of a path, on any OS's separators, lower-cased, without Windows' `.exe`.
pub fn base_name(path: &str) -> String {
    let b = path.rsplit(['/', '\\']).next().unwrap_or("").to_lowercase();
    b.strip_suffix(".exe").map(str::to_string).unwrap_or(b)
}

fn starts_with_any(s: &str, names: &[String]) -> bool {
    !s.is_empty() && names.iter().any(|n| s.starts_with(n.as_str()))
}

/// A process is the launcher when its program starts with one of the names, or it is the Flatpak's
/// sandbox (`bwrap`, `flatpak`) with such an argument (`bwrap --args 75 -- prismlauncher`).
pub fn is_launcher(p: &Proc, names: &[String]) -> bool {
    let command = base_name(&p.command);
    if starts_with_any(&command, names) {
        return true;
    }
    if command == "bwrap" || command == "flatpak" {
        return p.args.iter().any(|a| starts_with_any(&base_name(a), names));
    }
    false
}

/// Names from an environment variable (comma-separated), or the defaults. Tests set a name nothing
/// has, so a launcher the user has open doesn't change their outcome.
fn names(var: &str, default: &str) -> Vec<String> {
    let v = std::env::var(var).unwrap_or_else(|_| default.to_string());
    v.split(',').map(|n| n.trim().to_lowercase()).filter(|n| !n.is_empty()).collect()
}

/// Prism Launcher's program names: its own, and `prismrun`, what its Flatpak runs inside the sandbox.
pub fn prism_names() -> Vec<String> {
    names("MIRACLE_PRISM_PROCESSES", "prismlauncher,prismrun")
}

pub fn multimc_names() -> Vec<String> {
    names("MIRACLE_MULTIMC_PROCESSES", "multimc")
}

/// "name pid" for each running process that is the launcher; none when it's closed.
pub fn running(names: &[String]) -> Vec<String> {
    let me = std::process::id();
    list()
        .into_iter()
        .filter(|p| p.pid != me && is_launcher(p, names))
        .map(|p| format!("{} {}", base_name(&p.command), p.pid))
        .collect()
}

#[cfg(target_os = "linux")]
pub fn list() -> Vec<Proc> {
    let mut out = Vec::new();
    let Ok(dir) = std::fs::read_dir("/proc") else { return out };
    for e in dir.flatten() {
        let Some(pid) = e.file_name().to_str().and_then(|s| s.parse::<u32>().ok()) else { continue };
        let cmdline = std::fs::read(e.path().join("cmdline")).unwrap_or_default();
        let mut parts: Vec<String> =
            cmdline.split(|b| *b == 0).filter(|s| !s.is_empty()).map(|s| String::from_utf8_lossy(s).into_owned()).collect();
        let exe = std::fs::read_link(e.path().join("exe")).ok().map(|p| p.to_string_lossy().into_owned());
        let command = match exe {
            Some(x) => x,
            None if !parts.is_empty() => parts[0].clone(),
            None => std::fs::read_to_string(e.path().join("comm")).unwrap_or_default().trim().to_string(),
        };
        if !parts.is_empty() {
            parts.remove(0);
        }
        out.push(Proc { pid, command, args: parts });
    }
    out
}

#[cfg(windows)]
pub fn list() -> Vec<Proc> {
    use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::System::Diagnostics::ToolHelp::{
        CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS,
    };
    let mut out = Vec::new();
    unsafe {
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if snap == INVALID_HANDLE_VALUE {
            return out;
        }
        let mut e: PROCESSENTRY32W = std::mem::zeroed();
        e.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;
        let mut ok = Process32FirstW(snap, &mut e) != 0;
        while ok {
            let len = e.szExeFile.iter().position(|c| *c == 0).unwrap_or(e.szExeFile.len());
            let name = String::from_utf16_lossy(&e.szExeFile[..len]);
            out.push(Proc { pid: e.th32ProcessID, command: name, args: Vec::new() });
            ok = Process32NextW(snap, &mut e) != 0;
        }
        CloseHandle(snap);
    }
    out
}

#[cfg(not(any(target_os = "linux", windows)))]
pub fn list() -> Vec<Proc> {
    // macOS and the BSDs: ps gives the program and its arguments.
    let Ok(o) = std::process::Command::new("ps").args(["-axo", "pid=,args="]).output() else { return Vec::new() };
    String::from_utf8_lossy(&o.stdout)
        .lines()
        .filter_map(|l| {
            let l = l.trim_start();
            let (pid, rest) = l.split_once(' ')?;
            let mut it = rest.split_whitespace().map(str::to_string);
            let command = it.next()?;
            Some(Proc { pid: pid.parse().ok()?, command, args: it.collect() })
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn p(command: &str, args: &[&str]) -> Proc {
        Proc { pid: 1, command: command.into(), args: args.iter().map(|s| s.to_string()).collect() }
    }

    #[test]
    fn names_on_every_os() {
        let prism = vec!["prismlauncher".to_string(), "prismrun".to_string()];
        assert!(is_launcher(&p("/usr/bin/prismlauncher", &[]), &prism));
        assert!(is_launcher(&p("PrismLauncher.exe", &[]), &prism));
        assert!(is_launcher(&p("C:\\Program Files\\PrismLauncher\\prismlauncher.exe", &[]), &prism));
        assert!(is_launcher(&p("/app/bin/prismrun", &[]), &prism));
        assert!(is_launcher(&p("/usr/bin/bwrap", &["--args", "75", "--", "prismlauncher"]), &prism));
        assert!(is_launcher(&p("/usr/bin/flatpak", &["run", "/app/bin/prismrun"]), &prism));
        assert!(!is_launcher(&p("/usr/bin/bwrap", &["--", "firefox"]), &prism));
        assert!(!is_launcher(&p("miracle-installer.exe", &[]), &prism));
        let mmc = vec!["multimc".to_string()];
        assert!(is_launcher(&p("MultiMC.exe", &[]), &mmc));
        assert!(is_launcher(&p("D:\\Games\\MultiMC\\MultiMC.exe", &[]), &mmc));
        assert!(!is_launcher(&p("prismlauncher.exe", &[]), &mmc));
    }

    #[test]
    fn base_names() {
        assert_eq!(base_name("C:\\a\\B.EXE"), "b");
        assert_eq!(base_name("/a/b/prismrun"), "prismrun");
        assert_eq!(base_name("javaw.exe"), "javaw");
    }

    #[test]
    fn sees_itself() {
        // The list has this very process: proof it reads the system's list at all.
        let me = std::process::id();
        assert!(list().iter().any(|p| p.pid == me));
    }
}
