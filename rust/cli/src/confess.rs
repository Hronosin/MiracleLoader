//! `miracle confess` (alias `doctor`): lists everything wrong with your setup, then absolves you.


use miracle_core::error::Fail;
use miracle_core::java;
use miracle_core::{mojang, targets};

use crate::{files, project, toolchain};

struct Confession {
    sins: Vec<String>,
    virtues: usize,
}

impl Confession {
    fn virtue(&mut self, what: &str) {
        self.virtues += 1;
        println!("  [ok]  {what}");
    }

    fn sin(&mut self, what: &str, penance: &str) {
        println!("  [!!]  {what}");
        self.sins.push(format!("{what}. {penance}"));
    }

    fn aura(&self) -> String {
        let total = self.virtues + self.sins.len();
        let pct = if total == 0 { 100 } else { self.virtues * 100 / total };
        let state = if pct == 100 {
            "Semblance unlocked."
        } else if pct >= 75 {
            "Holding."
        } else if pct >= 40 {
            "Flickering."
        } else {
            "Broken. Retreat and fix it."
        };
        format!("Aura: {pct}%. {state}")
    }
}

pub fn run() -> miracle_core::error::Res<i32> {
    let mut c = Confession { sins: vec![], virtues: 0 };
    println!("Forgive me, Father, for I have built mods. Let's see.\n");
    java_check(&mut c);
    toolchain_check(&mut c);
    cache(&mut c);
    project_check(&mut c)?;
    display(&mut c);
    println!();
    println!("{}", c.aura());
    if c.sins.is_empty() {
        println!("No sins found. Go forth and mod.");
        return Ok(0);
    }
    println!("{} sin(s) confessed:", c.sins.len());
    for s in &c.sins {
        println!("  - {s}");
    }
    println!("Your sins are forgiven. They're still there, though.");
    Ok(1)
}

/// The native tool runs on no Java; the game, the baker and javac do. So: the Java it would use.
fn java_check(c: &mut Confession) {
    match java::find(false) {
        Some(j) => {
            let home = j.home();
            let version = std::fs::read_to_string(home.join("release"))
                .ok()
                .and_then(|t| t.lines().find_map(|l| l.strip_prefix("JAVA_RUNTIME_VERSION=").map(|v| v.replace('"', ""))))
                .unwrap_or_else(|| j.major.to_string());
            c.virtue(&format!("Java {version} ({})", home.display()));
            match java::find(true) {
                Some(_) => c.virtue("javac available"),
                None => c.sin("this Java has no compiler (a JRE?)", JDK_HINT),
            }
        }
        None => {
            c.sin(
                "no Java 25 found; MiracleLoader needs 25",
                "Install JDK 25 and point JAVA_HOME at it, or let miracle fetch Temurin 25 the first time it needs one",
            );
            c.sin("no javac (no JDK 25 at all)", JDK_HINT);
        }
    }
}

fn toolchain_check(c: &mut Confession) {
    match toolchain::loader_jar() {
        Ok(j) => c.virtue(&format!("MiracleLoader at {}", j.display())),
        Err(Fail::Heresy(h)) => c.sin("loader jar not found", &h),
        Err(_) => {}
    }
    match toolchain::toolchain_jar() {
        Ok(j) => c.virtue(&format!("MiracleToolChain library at {}", j.display())),
        Err(_) => println!("  (no MiracleToolChain library next to the toolchain: only --ascetic mods can be baked)"),
    }
}

fn cache(c: &mut Confession) {
    let home = mojang::home();
    let size = if !home.is_dir() {
        "empty".to_string()
    } else {
        match files::size(&home) {
            Ok(b) => format!("{} MB", b / (1024 * 1024)),
            Err(_) => "?".into(),
        }
    };
    c.virtue(&format!("cache at {} ({size})", home.display()));
    let dicts = mojang::dictionaries();
    let mut have: Vec<String> = match std::fs::read_dir(&dicts) {
        Ok(rd) => rd
            .flatten()
            .map(|e| {
                let p = e.path();
                format!("{}{}", files::name(&p), if p.join("mappings.txt").is_file() { " (obfuscated)" } else { "" })
            })
            .collect(),
        Err(_) => vec![],
    };
    have.sort();
    if !have.is_empty() {
        c.virtue(&format!("dictionaries: {}", have.join(", ")));
    }
}

fn project_check(c: &mut Confession) -> miracle_core::error::Res<()> {
    let p = match project::find(&crate::cwd()) {
        Ok(p) => p,
        Err(_) => {
            println!("  [--]  not inside a mod project (that's fine outside one)");
            return Ok(());
        }
    };
    c.virtue(&format!("project {} {} in {}", p.id, p.version, p.dir.display()));
    if p.uses_toolchain() {
        match toolchain::toolchain_jar() {
            Ok(_) => c.virtue("uses the MiracleToolChain library"),
            Err(Fail::Heresy(h)) => c.sin("the project depends on miracle-toolchain, but the library isn't here", &h),
            Err(_) => {}
        }
    }
    let r = (|| -> miracle_core::error::Res<()> {
        let primary = mojang::version(&p.minecraft)?;
        if primary.obfuscated() {
            c.sin(&format!("minecraft = \"{}\" is obfuscated", p.minecraft), &format!("Compile against 26.1+ and list {} in targets", p.minecraft));
        } else {
            c.virtue(&format!("compiles against Minecraft {}", p.minecraft));
        }
        for t in targets::expand(&p.targets)? {
            let v = mojang::version(&t)?;
            c.virtue(&format!("target {t}{}", if v.obfuscated() { " (obfuscated: gets a baked variant)" } else { "" }));
        }
        Ok(())
    })();
    match r {
        Ok(()) => {}
        Err(Fail::Silent { explained, .. }) => {
            c.sin(&format!("can't look up the project's versions: {explained}"), "Check your internet connection, or the version names")
        }
        Err(e) => return Err(e),
    }
    if p.jar().is_file() {
        c.virtue(&format!("last bake: {}", files::relativize(&p.dir, &p.jar())));
    }
    Ok(())
}

fn display(c: &mut Confession) {
    if cfg!(windows) || cfg!(target_os = "macos") {
        c.virtue("a desktop to open the game window on");
        return;
    }
    if std::env::var_os("DISPLAY").is_none() && std::env::var_os("WAYLAND_DISPLAY").is_none() {
        c.sin(
            "no DISPLAY or WAYLAND_DISPLAY: 'pray client' has nowhere to open a window",
            "Run from a desktop session, or use 'pray server' (or xvfb-run for the brave)",
        );
    } else {
        c.virtue("a display to open the game window on");
    }
}

/// How to get a JDK, said the way this system installs one.
const JDK_HINT: &str = if cfg!(windows) {
    "Install the full JDK (winget install EclipseAdoptium.Temurin.25.JDK)"
} else {
    "Install the full JDK (Fedora: java-25-openjdk-devel)"
};
