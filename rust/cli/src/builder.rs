//! `miracle bake` (alias `build`): compile (the JDK's javac, as the Java tool runs it in-process),
//! add fallbacks, jar, then check and bake against every target (the Java baker, miracle-bake,
//! through the Java tool's plumbing, which also labels raw graphics as the loader's Reach sees them).

use std::io::Write;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::time::Instant;

use miracle_core::error::{At, Fail, Res};
use miracle_core::modcard;
use miracle_core::mojang::{self, Version};
use miracle_core::targets;

use crate::files::{self, relativize};
use crate::project::{Project, MOD_FILE};
use crate::{delegate, heresy, toolchain};

pub fn build(p: &Project) -> Res<PathBuf> {
    let started = Instant::now();
    let primary = mojang::version(&p.minecraft)?;
    if primary.obfuscated() {
        return heresy(format!(
            "minecraft = \"{m}\" is obfuscated. Write and compile against an unobfuscated version (26.1 or newer) and put {m} in targets instead: miracle bake translates for it.",
            m = p.minecraft
        ));
    }
    println!("Baking {} {} against Minecraft {}", p.name, p.version, primary.id);
    let client = mojang::client_jar(&primary)?;
    let libs = mojang::compile_libraries(&primary)?;

    let classes = p.build_dir().join("classes");
    crate::dust::wipe(&classes)?;
    std::fs::create_dir_all(&classes).at(&classes)?;
    let mut base = vec![toolchain::loader_jar()?];
    if p.uses_toolchain() {
        base.push(toolchain::toolchain_jar()?);
    }
    if p.uses_horizon() {
        base.push(toolchain::horizon_jar(p.horizon_experimental())?);
    }
    base.extend(p.against.iter().cloned());

    let mut cp = base.clone();
    cp.extend(libs);
    cp.push(client.clone());
    compile(p, &p.dir.join("src"), &classes, &cp, "main sources")?;

    copy_tree(&p.dir.join("resources"), &classes)?;
    let card = classes.join(MOD_FILE);
    if card.exists() {
        return Err(Fail::io(format!("FileAlreadyExistsException: {}", card.display())));
    }
    files::copy(&p.dir.join(MOD_FILE), &card)?;
    mirror(p, &classes, &primary.id)?;

    let targets = targets::expand(&p.targets)?;
    if p.targets.iter().any(|t| targets::is_pattern(t)) {
        println!("  targets [{}] mean [{}]", p.targets.join(", "), targets.join(", "));
    }

    let fallbacks = p.dir.join("fallback");
    if fallbacks.is_dir() {
        for d in files::list(&fallbacks)?.into_iter().filter(|d| d.is_dir()) {
            let v = files::name(&d);
            if v == primary.id {
                println!("  fallback/{v} skipped: {v} is the version the main sources are written for");
                continue;
            }
            if !targets.contains(&v) && !targets.iter().any(|t| t.starts_with(&format!("{v}."))) {
                println!("  fallback/{v} skipped: {v} isn't in targets");
                continue;
            }
            let fv = mojang::version(&v)?;
            let mut fcp = base.clone();
            fcp.extend(mojang::compile_libraries(&fv)?);
            fcp.push(classes.clone());
            fcp.push(api(&fv)?);
            let out = classes.join("META-INF").join("miracle").join("fallback").join(&v);
            compile(p, &d.join("src"), &out, &fcp, &format!("fallbacks for {v}"))?;
        }
    }

    let jar = p.jar();
    write_jar(&classes, &jar)?;

    let mut args = vec!["--native".to_string(), format!("{}={}", primary.id, client.display())];
    if p.uses_toolchain() {
        args.push("--lib".into());
        args.push(toolchain::toolchain_jar()?.display().to_string());
    }
    for other in &p.against {
        args.push("--lib".into());
        args.push(other.display().to_string());
    }
    for t in &targets {
        if *t == primary.id {
            continue;
        }
        let v = mojang::version(t)?;
        let dict = mojang::dictionary(&v)?;
        if v.obfuscated() {
            args.push("--obf".into());
            args.push(format!("{t}={},{}", dict.join("client.jar").display(), dict.join("mappings.txt").display()));
        } else {
            args.push("--native".into());
            args.push(format!("{t}={}", dict.join("client.jar").display()));
        }
    }
    args.push(jar.display().to_string());
    plumbing("bake", &args)?;
    println!("Baked: {}", relativize(&p.dir, &jar));
    println!("{}", style(started.elapsed().as_millis() as u64));
    Ok(jar)
}

/// The Java half: `java -jar miracle.jar --plumbing-<what> args...` (the baker, the API jar, the label).
fn plumbing(what: &str, args: &[String]) -> Res<()> {
    let jar = toolchain::tool_jar()?;
    let java = toolchain::jdk("miracle bake")?;
    let mut c = Command::new(&java.java);
    c.arg("-jar").arg(&jar).arg(format!("--plumbing-{what}")).args(args);
    let _ = std::io::stdout().flush();
    match delegate::status(c, &java.java.display().to_string())? {
        0 => Ok(()),
        130 => Err(Fail::Interrupted),
        // the Java side said what went wrong, as the Java tool would have
        code => Err(Fail::Exit(code)),
    }
}

/// The launchers' mirror: an mcmod.info from miracle.mod.toml; one the mod brings stays.
pub fn mirror(p: &Project, classes: &Path, minecraft: &str) -> Res<()> {
    let mut warn = |w: String| println!("WARNING: {w}");
    let card = match modcard::read_dir(classes, &mut warn).at(&classes.join(MOD_FILE))? {
        Ok(c) => c,
        Err(e) => return heresy(e),
    };
    let own = classes.join(modcard::MIRROR);
    if own.exists() {
        let text = files::read(&own)?;
        let same_id = text.contains(&format!("\"{}\"", card.id));
        let same_version = text.contains(&format!("\"{}\"", card.version));
        if !same_id || !same_version {
            println!(
                "WARNING: resources/mcmod.info doesn't say {}{}{}, as miracle.mod.toml does; launchers show what it says. Delete it to have one made from miracle.mod.toml.",
                if same_id { String::new() } else { format!("id \"{}\"", card.id) },
                if !same_id && !same_version { " or " } else { "" },
                if same_version { String::new() } else { format!("version \"{}\"", card.version) }
            );
        }
        return Ok(());
    }
    if p.launcher_mirror {
        match modcard::mirror(classes, Some(minecraft), &mut |_| {}).at(&own)? {
            Ok(_) => {}
            Err(e) => return heresy(e),
        }
    }
    Ok(())
}

/// How stylish the bake was, by how long it took (Devil May Cry rules).
pub fn style(millis: u64) -> String {
    let rank = match millis {
        0..=2499 => "SSS  Smokin' Sexy Style!!  Jackpot!",
        2500..=3999 => "SS   Sick Skills!",
        4000..=6999 => "S    Savage!",
        7000..=11_999 => "A    Apocalyptic!",
        12_000..=19_999 => "B    Badass!",
        20_000..=39_999 => "C    Crazy!",
        _ => "D    Dismal. (first bakes download Minecraft; it gets better)",
    };
    format!("Style: {rank}  ({}s)", files::java_fixed1(millis as f64 / 1000.0))
}

/// A jar with readable names to compile against: the client itself, or an API jar from the dictionary.
pub fn api(v: &Version) -> Res<PathBuf> {
    let dict = mojang::dictionary(v)?;
    if !v.obfuscated() {
        return Ok(dict.join("client.jar"));
    }
    let api = dict.join("api.jar");
    let mappings = dict.join("mappings.txt");
    let mtime = |p: &Path| std::fs::metadata(p).and_then(|m| m.modified()).ok();
    if !api.is_file() || mtime(&mappings) > mtime(&api) {
        plumbing(
            "api",
            &[format!("{}={},{}", v.id, dict.join("client.jar").display(), mappings.display()), api.display().to_string()],
        )?;
    }
    Ok(api)
}

fn compile(p: &Project, src: &Path, out: &Path, cp: &[PathBuf], what: &str) -> Res<()> {
    if !src.exists() {
        return heresy(format!("No sources in {}", src.display()));
    }
    let mut sources: Vec<String> = files::walk(src)?.into_iter().map(|f| f.display().to_string()).filter(|f| f.ends_with(".java")).collect();
    sources.sort();
    if sources.is_empty() {
        return heresy(format!("No .java files in {}", src.display()));
    }
    std::fs::create_dir_all(out).at(out)?;
    let jdk = toolchain::jdk("miracle bake")?;
    let Some(javac) = jdk.javac() else {
        return heresy("This Java has no compiler. Install a JDK 25, not just a JRE (Fedora: sudo dnf install java-25-openjdk-devel).");
    };
    let mut args: Vec<String> = ["--release", "25", "-encoding", "UTF-8", "-Xlint:all,-serial,-path,-classfile,-processing", "-proc:none", "-d"]
        .map(String::from)
        .to_vec();
    args.push(out.display().to_string());
    args.push("-cp".into());
    args.push(files::classpath(cp));
    let n = sources.len();
    args.extend(sources);
    println!("  compiling {what} ({n} file{})", if n == 1 { "" } else { "s" });
    // an argument file: Windows' command line is 32K characters, a class path and a mod's sources aren't
    let argfile = p.build_dir().join(format!("javac-{}.args", std::process::id()));
    let text: String = args.iter().map(|a| format!("\"{}\"\n", a.replace('\\', "\\\\").replace('"', "\\\""))).collect();
    files::write(&argfile, &text)?;
    let _ = std::io::stdout().flush();
    let mut c = Command::new(&javac);
    c.arg(format!("@{}", argfile.display()));
    let code = delegate::status(c, &javac.display().to_string());
    let _ = std::fs::remove_file(&argfile);
    match code? {
        0 => Ok(()),
        _ => heresy(format!("The compiler has spoken against {what} (see above).")),
    }
}

fn copy_tree(from: &Path, to: &Path) -> Res<()> {
    if !from.is_dir() {
        return Ok(());
    }
    for f in files::walk(from)? {
        if !f.is_file() {
            continue;
        }
        let dest = to.join(f.strip_prefix(from).unwrap());
        std::fs::create_dir_all(dest.parent().unwrap()).at(&dest)?;
        files::copy(&f, &dest)?;
    }
    Ok(())
}

/// The mod's jar: the manifest first, then every file, sorted by path, as JarOutputStream wrote it.
fn write_jar(classes: &Path, jar: &Path) -> Res<()> {
    std::fs::create_dir_all(jar.parent().unwrap()).at(jar)?;
    let f = std::fs::File::create(jar).at(jar)?;
    let mut z = zip::ZipWriter::new(f);
    let opts = zip::write::SimpleFileOptions::default().compression_method(zip::CompressionMethod::Deflated);
    let zerr = |e: zip::result::ZipError| Fail::io(format!("{}: {e}", jar.display()));
    z.start_file("META-INF/MANIFEST.MF", opts).map_err(zerr)?;
    z.write_all(b"Manifest-Version: 1.0\r\nCreated-By: MiracleToolChain\r\n\r\n").at(jar)?;
    for f in files::files_under(classes)? {
        let name = f.strip_prefix(classes).unwrap().to_string_lossy().replace(std::path::MAIN_SEPARATOR, "/");
        z.start_file(name, opts).map_err(zerr)?;
        z.write_all(&std::fs::read(&f).at(&f)?).at(jar)?;
    }
    z.finish().map_err(zerr)?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn styles() {
        assert_eq!(style(1200), "Style: SSS  Smokin' Sexy Style!!  Jackpot!  (1.2s)");
        assert_eq!(style(45_000), "Style: D    Dismal. (first bakes download Minecraft; it gets better)  (45.0s)");
    }
}
