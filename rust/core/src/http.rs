//! Downloads with a cache: a file whose SHA-1 already matches is never fetched again.

use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use sha1::{Digest, Sha1};

use crate::error::{At, Fail, Res};

/// Sent with every download: the tool and its version, nothing about the person.
pub const USER_AGENT: &str = concat!("MiracleLoader/", env!("CARGO_PKG_VERSION"));

pub fn agent() -> &'static ureq::Agent {
    static AGENT: OnceLock<ureq::Agent> = OnceLock::new();
    AGENT.get_or_init(|| {
        ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(20))
            .timeout(Duration::from_secs(300))
            .redirects(8)
            .user_agent(USER_AGENT)
            .build()
    })
}

pub struct Job {
    pub url: String,
    pub dest: PathBuf,
    pub sha1: Option<String>,
}

pub fn text(url: &str) -> Res<String> {
    Ok(String::from_utf8_lossy(&bytes(url)?).into_owned())
}

/// Three tries, then the last failure.
pub fn bytes(url: &str) -> Res<Vec<u8>> {
    let mut last = String::new();
    for _ in 0..3 {
        match agent().get(url).call() {
            Ok(r) if r.status() == 200 => {
                let mut v = Vec::new();
                match r.into_reader().read_to_end(&mut v) {
                    Ok(_) => return Ok(v),
                    Err(e) => last = e.to_string(),
                }
            }
            Ok(r) => last = format!("HTTP {} for {url}", r.status()),
            Err(ureq::Error::Status(code, _)) => last = format!("HTTP {code} for {url}"),
            Err(e) => last = describe(&e),
        }
    }
    Err(Fail::io(last))
}

/// A transport failure in words, as Java's HttpClient would put it roughly.
pub fn describe(e: &ureq::Error) -> String {
    match e {
        ureq::Error::Status(code, r) => format!("HTTP {code} for {}", r.get_url()),
        ureq::Error::Transport(t) => t.to_string(),
    }
}

/// Fetches one file unless it's already there with the right hash. True if downloaded.
pub fn fetch(job: &Job) -> Res<bool> {
    if job.dest.is_file() && (job.sha1.is_none() || job.sha1.as_deref() == Some(sha1_file(&job.dest)?.as_str())) {
        return Ok(false);
    }
    let data = bytes(&job.url)?;
    if let Some(want) = &job.sha1 {
        if *want != sha1_hex(&data) {
            return Err(Fail::io(format!("checksum mismatch for {}", job.url)));
        }
    }
    let parent = job.dest.parent().unwrap();
    std::fs::create_dir_all(parent).at(parent)?;
    let tmp = part(&job.dest);
    std::fs::write(&tmp, &data).at(&tmp)?;
    std::fs::rename(&tmp, &job.dest).map_err(|e| Fail::fs2(&e, &tmp, Some(&job.dest)))?;
    Ok(true)
}

/// `<file>.part` next to it.
pub fn part(dest: &Path) -> PathBuf {
    let mut name = dest.file_name().unwrap().to_os_string();
    name.push(".part");
    dest.with_file_name(name)
}

/// Many files at once (16 at a time), with one progress line.
pub fn fetch_all(what: &str, jobs: &[Job]) -> Res<()> {
    if jobs.is_empty() {
        return Ok(());
    }
    let next = AtomicUsize::new(0);
    let done = AtomicUsize::new(0);
    let downloaded = AtomicUsize::new(0);
    let failure: Mutex<Option<Fail>> = Mutex::new(None);
    let out = Mutex::new(());
    std::thread::scope(|s| {
        for _ in 0..16.min(jobs.len()) {
            s.spawn(|| loop {
                if failure.lock().unwrap().is_some() {
                    return;
                }
                let i = next.fetch_add(1, Ordering::SeqCst);
                let Some(j) = jobs.get(i) else { return };
                match fetch(j) {
                    Ok(got) => {
                        if got {
                            downloaded.fetch_add(1, Ordering::SeqCst);
                        }
                        let n = done.fetch_add(1, Ordering::SeqCst) + 1;
                        if n % 200 == 0 || n == jobs.len() {
                            let _g = out.lock().unwrap();
                            print!("\r  {what}: {n}/{}", jobs.len());
                            use std::io::Write;
                            let _ = std::io::stdout().flush();
                        }
                    }
                    Err(e) => {
                        let mut f = failure.lock().unwrap();
                        if f.is_none() {
                            *f = Some(e);
                        }
                        return;
                    }
                }
            });
        }
    });
    if let Some(e) = failure.into_inner().unwrap() {
        return Err(e);
    }
    let n = downloaded.load(Ordering::SeqCst);
    println!("{}", if n == 0 { " (cached)".to_string() } else { format!(" ({n} downloaded)") });
    Ok(())
}

pub fn sha1_file(file: &Path) -> Res<String> {
    let mut f = std::fs::File::open(file).at(file)?;
    let mut h = Sha1::new();
    let mut buf = vec![0u8; 1 << 16];
    loop {
        let n = f.read(&mut buf).at(file)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(hex(&h.finalize()))
}

pub fn sha1_hex(data: &[u8]) -> String {
    hex(&Sha1::digest(data))
}

pub fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}
