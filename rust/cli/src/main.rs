//! MiracleToolChain's command line, natively: `miracle`. The same commands, aliases, output,
//! exit codes and files as the Java tool (tools/cli), which stays one release as a fallback.
//! Where Java is the point (compiling with javac, the baker, OPWGB's reader, the class scans of
//! zandatsu), it runs the Java parts on a Java 25 it finds, or fetches.

mod ascend;
mod bonfire;
mod builder;
mod cantor;
mod confess;
mod consecrate;
mod delegate;
mod dictionaries;
mod dust;
mod files;
mod genesis;
mod litany;
mod messages;
mod project;
mod rituals;
mod runner;
mod scribe;
mod scriptorium;
mod toolchain;
mod yukari;

use std::path::PathBuf;

use miracle_core::error::{Fail, Res, SilentKind};
use miracle_core::mojang;

pub const VERSION: &str = env!("CARGO_PKG_VERSION");

/// A user error, printed without more ado.
pub fn heresy<T>(msg: impl Into<String>) -> Res<T> {
    Err(Fail::Heresy(msg.into()))
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let code = match run(args) {
        Ok(c) => c,
        Err(Fail::Heresy(h)) => {
            eprintln!("HERESY: {h}");
            say_stderr(yukari::on_heresy(&h));
            1
        }
        Err(Fail::Silent { explained, seed, kind }) => {
            eprintln!("The heavens are silent: {explained}");
            say_stderr(yukari::on_files(kind, &seed));
            1
        }
        Err(Fail::Interrupted) => 130,
        Err(Fail::Exit(c)) => c,
    };
    use std::io::Write;
    let _ = std::io::stdout().flush();
    std::process::exit(code);
}

fn say_stderr(remark: String) {
    if let Some(line) = yukari::says(Some(&remark)) {
        eprintln!("{line}");
    }
}

/// The arguments after the command, picked apart as the Java tool does.
pub struct Args(pub Vec<String>);

impl Args {
    /// `list.remove("--flag")`: true if it was there (the first one goes).
    pub fn flag(&mut self, name: &str) -> bool {
        match self.0.iter().position(|a| a == name) {
            Some(i) => {
                self.0.remove(i);
                true
            }
            None => false,
        }
    }

    /// `--name value`, taken out; a name without a value is a heresy.
    pub fn option(&mut self, name: &str) -> Res<Option<String>> {
        let Some(i) = self.0.iter().position(|a| a == name) else { return Ok(None) };
        if i + 1 >= self.0.len() {
            return heresy(format!("{name} needs a value"));
        }
        let v = self.0.remove(i + 1);
        self.0.remove(i);
        Ok(Some(v))
    }

    /// The first word not starting with --, taken out.
    pub fn positional(&mut self, error: &str) -> Res<String> {
        match self.0.iter().position(|a| !a.starts_with("--")) {
            Some(i) => Ok(self.0.remove(i)),
            None => heresy(error),
        }
    }
}

pub fn cwd() -> PathBuf {
    std::env::current_dir().unwrap_or_else(|_| PathBuf::from("."))
}

fn run(args: Vec<String>) -> Res<i32> {
    if args.is_empty() || matches!(args[0].as_str(), "help" | "--help" | "-h") {
        help();
        return Ok(0);
    }
    let cmd = args[0].clone();
    let mut rest = Args(args[1..].to_vec());
    match cmd.as_str() {
        "genesis" | "new" => {
            if rest.flag("--templates") {
                genesis::list_templates();
                return Ok(0);
            }
            let ascetic = rest.flag("--ascetic");
            let horizon = rest.flag("--horizon");
            if ascetic && horizon {
                return heresy("--ascetic and --horizon: an ascetic doesn't cross event horizons. Pick one.");
            }
            let template = rest.option("--template")?;
            let pkg = rest.option("--package")?;
            let minecraft = rest.option("--minecraft")?;
            let name = rest.positional("genesis needs a name: miracle genesis my-mod")?;
            genesis::create(&cwd(), &name, pkg, minecraft, ascetic, template, horizon)?;
            Ok(0)
        }
        "classpath" => {
            // Plumbing for build scripts: a Minecraft client jar and the libraries it compiles against.
            let v = mojang::version(&rest.positional("classpath needs a Minecraft version")?)?;
            let mut cp = vec![mojang::client_jar(&v)?];
            cp.extend(mojang::compile_libraries(&v)?);
            println!("{}", files::classpath(&cp));
            Ok(0)
        }
        "bake" | "build" => {
            builder::build(&project::find(&cwd())?)?;
            Ok(0)
        }
        "pray" | "run" => {
            let mut extra = Vec::new();
            if let Some(d) = rest.0.iter().position(|a| a == "--") {
                extra = rest.0[d + 1..].to_vec();
                rest.0.truncate(d);
            }
            let version = rest.option("--version")?;
            let username = rest.option("--username")?;
            let no_build = rest.flag("--no-build");
            let eula = rest.flag("--eula");
            let mut jvm = Vec::new();
            while let Some(j) = rest.option("--jvm")? {
                jvm.push(j);
            }
            let side = rest.positional("pray for what? miracle pray client, or miracle pray server")?;
            runner::pray(
                &project::find(&cwd())?,
                runner::Options { side, version, build: !no_build, eula, username: username.unwrap_or_else(|| "Pilgrim".into()), jvm, extra },
            )
        }
        "ascend" | "publish" => ascend::run(&cwd(), rest.0),
        "confess" | "doctor" => confess::run(),
        "dictionary" | "mappings" => dictionaries::run(rest),
        "bonfire" | "backup" => bonfire::run(&cwd(), &rest.0, &bonfire::BONFIRE),
        "grace" => bonfire::run(&cwd(), &rest.0, &bonfire::GRACE),
        "scribe" | "assets" => {
            let force = rest.flag("--force");
            let title = rest.option("--title")?;
            let no_egg = rest.flag("--no-egg");
            let egg = if no_egg { Some(String::new()) } else { rest.option("--egg")? };
            let model = rest.flag("--model");
            let music = rest.flag("--music");
            scribe::run(&cwd(), &rest.0, title, egg, model, music, force)
        }
        "messages" | "todo" => messages::run(&cwd()),
        "exhume" | "opwgb" | "lacuna" | "gap" | "zandatsu" | "inspect" => delegate::run(&cmd, &rest.0),
        "litany" | "mods" => {
            let prism = rest.option("--prism")?;
            litany::list(&rest.0, prism)
        }
        "hagiography" | "mod" => {
            let prism = rest.option("--prism")?;
            let within = rest.option("--in")?;
            litany::card(&rest.0, within, prism)
        }
        "gradle" => rituals::gradle(rest.flag("--really")),
        "forge" | "neoforge" | "fabric" | "loom" => Ok(rituals::forge(&cmd)),
        "heresy" => rituals::heresy(&cwd()),
        "fast" => {
            let secs = rest.option("--seconds")?;
            if let Some(s) = &secs {
                if !(1..=6).contains(&s.len()) || !s.bytes().all(|b| b.is_ascii_digit()) {
                    return heresy(format!("--seconds wants a whole number of seconds, not '{s}'"));
                }
            }
            rituals::fast(secs.map(|s| s.parse().unwrap()).unwrap_or(40))
        }
        "tithe" => rituals::tithe(),
        "scriptorium" | "ide" => {
            let idea = rest.flag("--idea");
            let vscode = rest.flag("--vscode");
            let eclipse = rest.flag("--eclipse");
            scriptorium::run(&project::find(&cwd())?, idea, vscode || eclipse)
        }
        "consecrate" | "install" => {
            let prism = rest.option("--prism")?;
            consecrate::run(rest.0, prism)
        }
        "exorcise" | "clean" => {
            let yes = rest.flag("--yes");
            rituals::exorcise(&cwd(), yes)
        }
        "--version" | "version" => {
            println!("MiracleToolChain {VERSION}");
            if VERSION.starts_with("1.0.") {
                if let Some(j) = yukari::says(Some(
                    "Version one. I've watched empires take longer to get there, and fewer of them came with a spec. Congratulations, darling. Now keep your promises.",
                )) {
                    println!("{j}");
                }
            }
            Ok(0)
        }
        _ => heresy(format!("'{cmd}' is not in the scripture. Try: miracle help")),
    }
}

fn help() {
    print!(
        "{}",
        r#"MiracleToolChain %s: Forge hammers, Fabric stitches, we just pray.

  miracle genesis <name>          (new)     create a mod project. Let there be mod.
      --package com.you.mod  --minecraft 26.2
      --ascetic           no MiracleToolChain library, just RGCT and you
      --horizon           with Event Horizon Extension too (experimental: math, raycasts,
                          forces, attributes, auras, scheduler, particles)
      --template aura     start from a template: aura (RWBY), stylish (DMC),
                          zandatsu (MGR:R), you-died (Dark Souls), grace (Elden Ring)
      --templates         describe them
  miracle bake                    (build)   compile, check against every target, bake
  miracle pray client|server      (run)     bake, then play it with MiracleLoader
      --version 1.21.11   run a target version (uses its baked variant)
      --username Name     offline name for the client (default: Pilgrim)
      --eula              accept Mojang's EULA for the server (theirs is real)
      --no-build          don't bake first
      -- ...              anything after this goes to the game
  miracle ascend modrinth|github  (publish) bake, then publish the jar as a new version
      --dry-run           show what would go up, send nothing
      -m "text" | --notes CHANGES.md   the changelog   --type release|beta|alpha
      --project slug      Modrinth project (else modrinth = "..." in miracle.project.toml)
      --repo you/mod      GitHub repository (else github = "...")  --tag v1.0  --draft
      tokens: MODRINTH_TOKEN; GITHUB_TOKEN, GH_TOKEN or gh auth login
  miracle confess                 (doctor)  list what's wrong with your setup, and your Aura
  miracle dictionary <v|26.*|>=1.21.11|latest>...  (mappings)  fetch what baking needs; --list
  miracle bonfire [list|rest [name]]  (backup)  checkpoint the worlds in run/; rest to go back
  miracle grace ...                         the same, for the Tarnished
  miracle scribe item|block|entity|fluid <name>  (assets) models, placeholder texture, names, loot table
      --title "Holy Wafer"   the English name   --force   overwrite
      --egg zombie           entity: borrow a vanilla spawn egg's look instead of a placeholder
      --no-egg               entity: no spawn egg, no loot (a projectile, say)
      --model                entity: a Blockbench geometry (a biped) and a texture to paint over,
                             for Being.sculpted()
  miracle scribe particle <name>  its picture list and a soft white dot to tint, for
                         Event Horizon's Hawking.radiation
  miracle scribe nebula <name>  a particle effect in Bedrock's format (what Snowstorm exports)
                         and its texture, for Event Horizon's Hawking.nebula
  miracle scribe sound <name> <file>  a sound: to Ogg Vorbis (mono, so it comes from a place),
                         sounds.json and its subtitle; again with the same name adds a variant
      --music                stereo and streamed, no subtitle (unless --title)
  miracle messages                (todo)    TODO/FIXME/HACK/XXX, as messages on the ground
  miracle litany [folder|instance]  (mods)  the mods in a mods folder, a game folder or a Prism
                         instance (by name): ours, Fabric's, Quilt's, (Neo)Forge's, as a table
  miracle hagiography <id|jar>    (mod)     one mod's card: description, authors, contributors,
                                            license, links, icon, and what launchers see
      --in <folder|instance>   where to look the id up (default: as litany)
  miracle zandatsu [jar]          (inspect) cut a mod jar open: patches, library use, bakes
  miracle exorcise [--yes]        (clean)   cast out build/, logs, crash reports (worlds spared)
  miracle exhume <fabric mod jar>...  (opwgb)  dig up a Fabric mod: what of it OPWGB would bring
                         back, and what's still missing for the rest
      --detail            every mixin, injection and member, and what it becomes
      --minecraft 26.3    check the targets against the game (and judge TAIL exactly)
      --game client.jar   the same, against any jar of game classes
  miracle lacuna <fabric mod jar|folder>...  (gap)  the Fabric API they use that Miracle Embroidery
                         hasn't got: classes and members, by package, and which mods want them
                         (jars inside them too), the methods Fabric API injects into the game's
                         classes as well. Exit code 1 when something is missing, 2 when it
                         couldn't look
      --detail            which of each mod's classes use it
      --embroidery JAR    against that jar (default: miracle-embroidery.jar next to miracle.jar)
      --minecraft 26.4.1  walk the game's classes too: injected methods called through a
                         subclass, what Embroidery's classes inherit from the game's
      --game client.jar   the same, against any jar of game classes
  miracle scriptorium             (ide)     project files for IntelliJ IDEA, VS Code and Eclipse:
                                            the class path, sources, fallback modules, run configurations
      --idea | --vscode | --eclipse   only those
  miracle consecrate "Instance"   (install) put MiracleLoader and the library into a Prism instance
      --list              the instances   --uninstall   take it out again
      --prism "folder"    Prism's data folder, if it isn't in the usual place (or PRISM_DATA)

Rituals nobody needs:
  miracle gradle [--really]       a faithful reenactment of a Gradle build. Builds nothing.
  miracle forge                   did you mean: miracle?
  miracle heresy                  find Forge/Fabric/Mixin imports, assign penance
  miracle fast [--seconds 40]     the Great Lent of the build: do nothing, with feeling
  miracle tithe                   offer 10% of your cache to the heavens (deletes nothing)

Downloads are cached in ~/.cache/miracle ($MIRACLE_HOME).
"#
        .replacen("%s", VERSION, 1)
    );
}

#[allow(dead_code)]
fn _kinds(_: SilentKind) {}
