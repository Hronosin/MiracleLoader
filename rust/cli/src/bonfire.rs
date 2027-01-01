//! `miracle bonfire` (Dark Souls) / `miracle grace` (Elden Ring) / `miracle backup`: checkpoints
//! for the worlds in run/. A running game holds its world's session.lock: lighting needs
//! --anyway then, resting refuses.

use std::path::{Path, PathBuf};

use miracle_core::error::{At, Res};

use crate::files::{self, human, relativize};
use crate::{heresy, project};

pub struct Voice {
    lit: &'static str,
    rested: &'static str,
    none: &'static str,
    noun: &'static str,
    command: &'static str,
}

pub const BONFIRE: Voice = Voice {
    lit: "BONFIRE LIT",
    rested: "You rested at the bonfire. Enemies have respawned.",
    none: "No bonfires lit yet. Light one: miracle bonfire",
    noun: "bonfire",
    command: "bonfire",
};

pub const GRACE: Voice = Voice {
    lit: "SITE OF GRACE DISCOVERED",
    rested: "You rested at the site of grace. The world is as it was.",
    none: "No grace found yet. Touch some: miracle grace",
    noun: "site of grace",
    command: "grace",
};

fn stamp() -> String {
    chrono::Local::now().format("%Y-%m-%d_%H-%M-%S").to_string()
}

pub fn run(dir: &Path, args: &[String], voice: &Voice) -> Res<i32> {
    let p = project::find(dir)?;
    let anyway = args.iter().any(|a| a == "--anyway");
    let words: Vec<&String> = args.iter().filter(|a| !a.starts_with("--")).collect();
    let action = words.first().map(|s| s.as_str()).unwrap_or("light");
    let sides = sides(&p.dir)?;
    if sides.is_empty() {
        return heresy("No worlds yet: run/ is empty. Pray first (miracle pray client|server).");
    }
    if action != "list" {
        let busy = in_use(&sides)?;
        if !busy.is_empty() {
            let which = busy.iter().map(|w| relativize(&p.dir, w)).collect::<Vec<_>>().join(", ");
            if action == "rest" {
                return heresy(format!(
                    "The game is running in {which}. Close it first: a running game would save over the world you rest at."
                ));
            }
            if !anyway {
                return heresy(format!(
                    "The game is running in {which}, and still writing to it: a copy now may be torn. Close it first, or light it anyway: miracle {} --anyway (after /save-all, it's usually fine).",
                    voice.command
                ));
            }
            println!("  the game is running in {which}: lighting anyway, as asked");
        }
    }
    match action {
        "light" => light(&p.dir, &sides, voice),
        "list" => list(&sides, voice),
        "rest" => rest(&sides, words.get(1).map(|s| s.as_str()), voice),
        _ => heresy("bonfire what? light, list or rest"),
    }
}

fn is_client(side: &Path) -> bool {
    files::name(side).starts_with("client")
}

/// The server keeps its world in world/, the client keeps all of them in saves/.
fn world(side: &Path) -> PathBuf {
    side.join(if is_client(side) { "saves" } else { "world" })
}

fn bonfires(side: &Path) -> PathBuf {
    side.join("bonfires")
}

fn sides(dir: &Path) -> Res<Vec<PathBuf>> {
    let run = dir.join("run");
    if !run.is_dir() {
        return Ok(vec![]);
    }
    Ok(files::list(&run)?.into_iter().filter(|d| world(d).is_dir()).collect())
}

/// The worlds a running game has open: it holds a lock on each one's session.lock.
pub fn in_use(sides: &[PathBuf]) -> Res<Vec<PathBuf>> {
    let mut busy = Vec::new();
    for side in sides {
        let w = world(side);
        let worlds = if is_client(side) { files::list(&w)?.into_iter().filter(|d| d.is_dir()).collect() } else { vec![w] };
        for world in worlds {
            if locked(&world.join("session.lock")) {
                busy.push(world);
            }
        }
    }
    Ok(busy)
}

/// True if another process holds a lock on the file (as Java's FileChannel.tryLock sees it:
/// fcntl record locks on Unix, LockFileEx on Windows). Can't tell: false.
pub fn locked(lock: &Path) -> bool {
    if !lock.is_file() {
        return false;
    }
    let Ok(f) = std::fs::OpenOptions::new().write(true).open(lock) else { return false };
    try_lock(&f)
}

#[cfg(unix)]
fn try_lock(f: &std::fs::File) -> bool {
    use std::os::unix::io::AsRawFd;
    let mut fl: libc::flock = unsafe { std::mem::zeroed() };
    fl.l_type = libc::F_WRLCK as _;
    fl.l_whence = libc::SEEK_SET as _;
    fl.l_start = 0;
    fl.l_len = 0;
    let r = unsafe { libc::fcntl(f.as_raw_fd(), libc::F_SETLK, &fl) };
    if r == -1 {
        let err = std::io::Error::last_os_error().raw_os_error();
        return err == Some(libc::EAGAIN) || err == Some(libc::EACCES);
    }
    fl.l_type = libc::F_UNLCK as _;
    unsafe { libc::fcntl(f.as_raw_fd(), libc::F_SETLK, &fl) };
    false
}

#[cfg(windows)]
fn try_lock(f: &std::fs::File) -> bool {
    use std::os::windows::io::AsRawHandle;
    use windows_sys::Win32::Storage::FileSystem::{LockFileEx, UnlockFileEx, LOCKFILE_EXCLUSIVE_LOCK, LOCKFILE_FAIL_IMMEDIATELY};
    use windows_sys::Win32::System::IO::OVERLAPPED;
    let h = f.as_raw_handle() as windows_sys::Win32::Foundation::HANDLE;
    let mut ov: OVERLAPPED = unsafe { std::mem::zeroed() };
    let ok = unsafe { LockFileEx(h, LOCKFILE_EXCLUSIVE_LOCK | LOCKFILE_FAIL_IMMEDIATELY, 0, u32::MAX, u32::MAX, &mut ov) };
    if ok == 0 {
        return std::io::Error::last_os_error().raw_os_error() == Some(33); // ERROR_LOCK_VIOLATION
    }
    let mut ov2: OVERLAPPED = unsafe { std::mem::zeroed() };
    unsafe { UnlockFileEx(h, 0, u32::MAX, u32::MAX, &mut ov2) };
    false
}

fn light(dir: &Path, sides: &[PathBuf], voice: &Voice) -> Res<i32> {
    let name = stamp();
    for side in sides {
        let to = fresh(&bonfires(side), &name);
        copy(&world(side), &to)?;
        println!("  {}  ({})", relativize(dir, &to), human(files::size(&to)?));
    }
    println!("{}", voice.lit);
    Ok(0)
}

fn list(sides: &[PathBuf], voice: &Voice) -> Res<i32> {
    let mut any = false;
    for side in sides {
        if !bonfires(side).is_dir() {
            continue;
        }
        let mut b: Vec<PathBuf> = files::list(&bonfires(side))?.into_iter().filter(|d| d.is_dir()).collect();
        b.reverse();
        for x in b {
            println!("  {}  {}", files::name(side), files::name(&x));
            any = true;
        }
    }
    if !any {
        println!("{}", voice.none);
    }
    Ok(0)
}

fn rest(sides: &[PathBuf], name: Option<&str>, voice: &Voice) -> Res<i32> {
    let mut done = Vec::new();
    for side in sides {
        let Some(from) = pick(side, name)? else { continue };
        let keep = fresh(&bonfires(side), &format!("{}_before-rest", stamp()));
        std::fs::create_dir_all(keep.parent().unwrap()).at(&keep)?;
        std::fs::rename(world(side), &keep).map_err(|e| miracle_core::error::Fail::fs2(&e, &world(side), Some(&keep)))?;
        copy(&from, &world(side))?;
        done.push(format!("{} <- {} (the world you left is {})", files::name(side), files::name(&from), files::name(&keep)));
    }
    if done.is_empty() {
        match name {
            None => println!("{}", voice.none),
            Some(n) => println!("No {} named {n}.", voice.noun),
        }
        return Ok(1);
    }
    for d in &done {
        println!("  {d}");
    }
    println!("{}", voice.rested);
    Ok(0)
}

/// The named bonfire, or the newest that wasn't made by resting.
fn pick(side: &Path, name: Option<&str>) -> Res<Option<PathBuf>> {
    if !bonfires(side).is_dir() {
        return Ok(None);
    }
    if let Some(n) = name {
        let b = bonfires(side).join(n);
        return Ok(b.is_dir().then_some(b));
    }
    Ok(files::list(&bonfires(side))?
        .into_iter()
        .filter(|b| b.is_dir() && !files::name(b).ends_with("_before-rest"))
        .max())
}

/// dir/name, or dir/name-2, -3... if a bonfire was already lit that second.
fn fresh(dir: &Path, name: &str) -> PathBuf {
    let mut p = dir.join(name);
    let mut i = 2;
    while p.exists() {
        p = dir.join(format!("{name}-{i}"));
        i += 1;
    }
    p
}

fn copy(from: &Path, to: &Path) -> Res<()> {
    for f in files::walk(from)? {
        let rel = f.strip_prefix(from).unwrap();
        let dest = if rel.as_os_str().is_empty() { to.to_path_buf() } else { to.join(rel) };
        if f.is_dir() {
            std::fs::create_dir_all(&dest).at(&dest)?;
        } else if files::name(&f) != "session.lock" {
            std::fs::create_dir_all(dest.parent().unwrap()).at(&dest)?;
            files::copy(&f, &dest)?;
            if let Ok(m) = std::fs::metadata(&f).and_then(|m| m.modified()) {
                let _ = std::fs::File::options().write(true).open(&dest).and_then(|h| h.set_modified(m));
            }
        }
    }
    Ok(())
}
