//! Commands nobody needs (gradle, forge, heresy, fast, tithe), and exorcise, which is useful.
//! MIRACLE_IMPATIENT=1 (plainly, MIRACLE_NO_PAUSES=1) skips every pause.

use std::io::Write;
use std::path::{Path, PathBuf};
use std::time::{Duration, Instant};

use miracle_core::env;
use miracle_core::error::{Fail, Res};
use miracle_core::mojang;
use regex::Regex;

use crate::files::{self, human, relativize};
use crate::project;

pub fn gradle(really: bool) -> Res<i32> {
    let scale: u64 = if really { 300_000 } else { 20_000 };
    let phases = [
        "Starting a Gradle Daemon (subsequent builds will be faster)",
        "> Configure project :",
        "> Downloading https://maven.example.invalid/the-entire-internet-1.0.pom",
        "> Resolving dependencies of configuration ':minecraftDeobfuscatedRuntimeElementsForRemapping'",
        "> Remapping Minecraft (this may take a while)",
        "> Decompiling Minecraft (this will take a while)",
        "> Applying 4117 access transformers",
        "> Task :genSourcesWithTheOtherDecompiler",
        "> Task :compileJava",
        "> Task :reobfJar",
        "> Task :downloadAssets",
        "> Idle",
    ];
    let start = Instant::now();
    for (i, p) in phases.iter().enumerate() {
        println!("{p}");
        let pct = (i + 1) * 100 / phases.len();
        let fake = start.elapsed().as_millis() as u64 * if really { 1 } else { 15 } + i as u64 * 13_000;
        println!(
            "{} {pct}% {} [{}m {}s]",
            bar(pct),
            if i < 4 { "CONFIGURING" } else { "EXECUTING" },
            fake / 60_000,
            fake / 1000 % 60
        );
        pause(scale / phases.len() as u64);
    }
    println!(
        "
Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.0.

BUILD SUCCESSFUL in 5m 3s
47 actionable tasks: 47 executed

...just kidding. There is no Gradle here, and nothing was built.
The real thing takes a few seconds: miracle bake
Forge hammers. Fabric stitches. Miracle just happens."
    );
    Ok(0)
}

fn bar(pct: usize) -> String {
    let filled = pct * 13 / 100;
    format!("<{}{}>", "=".repeat(filled), "-".repeat(13 - filled))
}

pub fn forge(asked: &str) -> i32 {
    println!("'{asked}' is not a miracle command. Did you mean:");
    println!(
        "
    miracle bake      (compile, check, bake: seconds)
    miracle gradle    (if you miss the waiting)

Forge hammers. Fabric stitches. Miracle just happens."
    );
    1
}

pub fn heresy(dir: &Path) -> Res<i32> {
    let root = sources_root(dir)?;
    let re = Regex::new(
        r"(?m)^[ \t\n\x0B\f\r]*import[ \t\n\x0B\f\r]+(static[ \t\n\x0B\f\r]+)?(net\.minecraftforge|net\.neoforged|net\.fabricmc|org\.quiltmc|org\.spongepowered\.asm|dev\.architectury)[^ \t\n\x0B\f\r]*;",
    )
    .unwrap();
    let mut found = Vec::new();
    for f in java_files(&root)? {
        let text = files::read(&f)?;
        for m in re.captures_iter(&text) {
            let whole = m.get(0).unwrap();
            let line = text[..whole.start()].matches('\n').count() + 1;
            found.push(format!(
                "{}:{line}  {}   <- {}",
                relativize(&root, &f),
                miracle_core::jstr::strip(whole.as_str()),
                penance(&m[2])
            ));
        }
    }
    if found.is_empty() {
        println!("No heresy found in {}. Suspicious, but congratulations.", root.display());
        return Ok(0);
    }
    let n = found.len();
    println!("The Inquisition has found {n} heres{}:", if n == 1 { "y" } else { "ies" });
    for h in &found {
        println!("  {h}");
    }
    println!("Penance: {n} Hail Mar{}, and a rewrite with RGCT.", if n == 1 { "y" } else { "ies" });
    Ok(1)
}

fn penance(pkg: &str) -> &'static str {
    match pkg {
        "net.minecraftforge" => "Forge. The hammer has fallen",
        "net.neoforged" => "NeoForge. New hammer, same anvil",
        "net.fabricmc" => "Fabric. Stitched, not blessed",
        "org.quiltmc" => "Quilt. Fabric, with extra patches",
        "org.spongepowered.asm" => "Mixin. Cringe, as foretold",
        _ => "Architectury. Heresy on every platform at once",
    }
}

/// The .java files under `root`, sorted by path (Files.walk, filtered, sorted).
pub fn java_files(root: &Path) -> Res<Vec<PathBuf>> {
    let mut v: Vec<PathBuf> = files::walk(root)?.into_iter().filter(|p| p.to_string_lossy().ends_with(".java")).collect();
    files::sort_paths(&mut v);
    Ok(v)
}

pub fn fast(seconds: u32) -> Res<i32> {
    println!("The fast begins. No builds, no downloads, no Gradle. Reflect on your code.");
    let mut left = seconds;
    while left > 0 {
        print!("\r  {left}s of abstinence left   ");
        let _ = std::io::stdout().flush();
        pause(1000);
        left -= 1;
    }
    println!("\rThe fast is over. You have built nothing, and you are better for it.");
    Ok(0)
}

pub fn tithe() -> Res<i32> {
    let home = mojang::home();
    let cache = files::size(&home)?;
    println!("Your cache: {} at {}", human(cache), home.display());
    println!("A tithe of {} has been offered.", human(cache / 10));
    println!("(Symbolically. Nothing was deleted. For actual cleaning: miracle exorcise)");
    Ok(0)
}

pub fn exorcise(dir: &Path, yes: bool) -> Res<i32> {
    let p = project::find(dir)?;
    let mut demons = Vec::new();
    if p.build_dir().is_dir() {
        demons.push(p.build_dir());
    }
    let run = p.dir.join("run");
    if run.is_dir() {
        for side in files::list(&run)?.into_iter().filter(|s| s.is_dir()) {
            for junk in ["logs", "crash-reports", "debug"] {
                if side.join(junk).is_dir() {
                    demons.push(side.join(junk));
                }
            }
        }
    }
    if demons.is_empty() {
        println!("This project is clean. The priest leaves disappointed.");
        return Ok(0);
    }
    let mut total = 0;
    for d in &demons {
        let s = files::size(d)?;
        total += s;
        println!("  {}  ({})", relativize(&p.dir, d), human(s));
    }
    if !yes {
        println!("{} demon(s), {}. Say the words to cast them out: miracle exorcise --yes", demons.len(), human(total));
        return Ok(0);
    }
    for d in &demons {
        crate::dust::wipe(d)?;
    }
    println!("The power of Miracle compels you! {} cast out. Worlds and configs were spared.", human(total));
    Ok(0)
}

pub fn pause(millis: u64) {
    if env::var("MIRACLE_IMPATIENT").as_deref() != Some("1") && env::var("MIRACLE_NO_PAUSES").as_deref() != Some("1") {
        std::thread::sleep(Duration::from_millis(millis));
    }
}

/// src/ of the project here or above, or this folder if there's no project.
pub fn sources_root(dir: &Path) -> Res<PathBuf> {
    match project::find(dir) {
        Ok(p) if p.dir.join("src").is_dir() => return Ok(p.dir.join("src")),
        Ok(_) | Err(Fail::Heresy(_)) => {}
        Err(e) => return Err(e),
    }
    Ok(files::normalize(&files::absolute(dir)))
}
