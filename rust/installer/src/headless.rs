//! The installer without a window: for scripts, tests and those who'd rather type.
//!
//! ```text
//! miracle-hub --list
//! miracle-hub --install --launcher prism --instance "X" [--version 26.4.1] [--java auto|leave|PATH] [--yes]
//! miracle-hub --install --launcher official --version 26.4.1
//! miracle-hub --uninstall --launcher prism --instance "X"
//! miracle-hub --repair --instance "X"            (--check: only say what's wrong)
//! miracle-hub --share --instance "X" --out X.zip [--saves]
//! miracle-hub --releases                                (the versions on GitHub, from 1.52.1 on)
//! miracle-hub --install ... --release 1.53.1           (that version, checked against its SHA256SUMS)
//! miracle-hub --update [--launcher K] [--release V]    (every install older than this version)
//! miracle-hub --import X.zip [--launcher prism|multimc]
//! ```
//!
//! `miracle-hub` is `miracle-installer`, renamed in 1.54 (Sacerdos Miraculi): either name works.

use miracle_installer::*;
use std::io::{BufRead, Write};
use std::path::PathBuf;

#[derive(Default, Debug)]
struct Args {
    mode: Option<&'static str>,
    launcher: Option<Kind>,
    dir: Option<PathBuf>,
    instance: Option<String>,
    version: Option<String>,
    java: Option<String>,
    yes: bool,
    toolchain: bool,
    horizon: bool,
    fabric: bool,
    lang: Option<Lang>,
    out: Option<PathBuf>,
    saves: bool,
    release: Option<String>,
    zip: Option<PathBuf>,
}

fn parse(args: Vec<String>) -> std::result::Result<Args, String> {
    let mut a = Args { toolchain: true, ..Args::default() };
    let mut it = args.into_iter();
    while let Some(arg) = it.next() {
        let (name, inline) = match arg.split_once('=') {
            Some((n, v)) if n.starts_with("--") => (n.to_string(), Some(v.to_string())),
            _ => (arg.clone(), None),
        };
        let value =
            |it: &mut std::vec::IntoIter<String>| inline.clone().or_else(|| it.next()).ok_or(format!("{name} needs a value"));
        match name.as_str() {
            "--install" | "-i" => a.mode = Some("install"),
            "--uninstall" | "-u" => a.mode = Some("uninstall"),
            "--list" | "-l" => a.mode = Some("list"),
            "--check" => a.mode = Some("check"),
            "--repair" | "--fix" => a.mode = Some("repair"),
            "--share" | "--export" => a.mode = Some("share"),
            "--out" | "-o" => a.out = Some(PathBuf::from(value(&mut it)?)),
            "--saves" => a.saves = true,
            "--releases" => a.mode = Some("releases"),
            "--release" => a.release = Some(value(&mut it)?.trim_start_matches('v').to_string()),
            "--update" => a.mode = Some("update"),
            "--import" => {
                a.mode = Some("import");
                a.zip = Some(PathBuf::from(value(&mut it)?));
            }
            "--help" | "-h" | "/?" => a.mode = Some("help"),
            "--about" => a.mode = Some("about"),
            "--launcher" => {
                let v = value(&mut it)?;
                a.launcher = Some(Kind::from_key(&v).ok_or(format!("--launcher {v}: prism, multimc or official"))?);
            }
            "--dir" | "--prism" | "--minecraft-dir" => a.dir = Some(PathBuf::from(value(&mut it)?)),
            "--instance" => a.instance = Some(value(&mut it)?),
            "--version" => a.version = Some(value(&mut it)?),
            "--java" => a.java = Some(value(&mut it)?),
            "--yes" | "-y" => a.yes = true,
            "--no-toolchain" => a.toolchain = false,
            "--toolchain" => a.toolchain = true,
            "--horizon" => a.horizon = true,
            "--fabric" => a.fabric = true,
            "--lang" => a.lang = Lang::from_tag(&value(&mut it)?),
            other => return Err(format!("unknown argument {other} (--help lists them)")),
        }
    }
    Ok(a)
}

pub fn run(raw: Vec<String>) -> i32 {
    let a = match parse(raw) {
        Ok(a) => a,
        Err(e) => {
            eprintln!("{e}");
            return 2;
        }
    };
    let lang = a.lang.unwrap_or_else(Lang::system);
    match a.mode {
        None | Some("help") => {
            println!("{}", usage(lang));
            if a.mode.is_some() {
                0
            } else {
                2
            }
        }
        Some("list") => {
            list(&a, lang);
            0
        }
        Some("about") => {
            println!("{}", about(lang));
            0
        }
        Some("releases") => match releases::list() {
            Ok(list) => {
                for r in list {
                    let here = if r.version == payload::VERSION { "   (inside this program)" } else { "" };
                    println!("{}{here}", r.version);
                }
                0
            }
            Err(e) => {
                eprintln!("{}", e.text(lang));
                1
            }
        },
        Some(mode @ ("check" | "repair" | "share" | "import" | "update")) => match received(&a, mode, lang) {
            Ok(code) => code,
            Err(e) => {
                eprintln!("{}", e.text(lang));
                1
            }
        },
        Some(mode) => match act(&a, mode, lang) {
            Ok(code) => code,
            Err(e) => {
                eprintln!("{}", e.text(lang));
                1
            }
        },
    }
}

/// Where this program came from, to check it against the release page.
fn about(lang: Lang) -> String {
    let exe = std::env::current_exe().map(|p| p.display().to_string()).unwrap_or_default();
    let hash = payload::own_sha256().unwrap_or("?");
    let page = format!("https://github.com/Hronosin/MiracleLoader/releases/tag/v{}", payload::VERSION);
    if lang == Lang::Ru {
        format!(
            "Установщик MiracleLoader {v}\nкоммит  {c}\nSHA-256 {hash}\n        ({exe})\n\
             Сверьте SHA-256 с указанным на странице релиза: {page}",
            v = payload::VERSION,
            c = payload::COMMIT
        )
    } else {
        format!(
            "MiracleLoader installer {v}\ncommit  {c}\nSHA-256 {hash}\n        ({exe})\n\
             Compare the SHA-256 with the one on the release page: {page}",
            v = payload::VERSION,
            c = payload::COMMIT
        )
    }
}

fn usage(lang: Lang) -> String {
    let v = payload::VERSION;
    let body = if lang == Lang::Ru {
        "Без аргументов открывается окно установщика.\n\n\
         miracle-hub --about\n    версия, коммит и SHA-256 этой программы, чтобы сверить со страницей релиза\n\
         miracle-hub --list\n    лаунчеры, их сборки и где уже стоит MiracleLoader\n\
         miracle-hub --install --launcher prism|multimc --instance \"Имя\" [--version 26.4.1]\n    \
         в сборку; если такой нет и указана --version, она создаётся\n\
         miracle-hub --install --launcher official --version 26.4.1\n    \
         в .minecraft: версия и профиль для Minecraft Launcher (и лаунчеров, читающих .minecraft, вроде TLauncher)\n\
         miracle-hub --uninstall --launcher ... (--instance \"Имя\" | --version 26.4.1)\n\
         miracle-hub --repair --instance \"Имя\"\n    \
         починить сборку с другого компьютера: обёртки и Java, которых здесь нет (--check: только показать)\n\
         miracle-hub --share --instance \"Имя\" [--out Файл.zip] [--saves]\n    \
         упаковать сборку для друга: без своей Java, обёрток, логов (и миров, без --saves)\n\
         miracle-hub --import Файл.zip\n    положить присланную сборку в лаунчер (и сразу починить)\n\
         miracle-hub --releases\n    версии на GitHub (начиная с 1.52.1, у них есть SHA256SUMS)\n\
         miracle-hub --update [--launcher K] [--release V]\n    обновить все установки старее этой версии\n\n\
         --release V        другая версия вместо встроенной: скачивается с GitHub и сверяется с SHA256SUMS\n\
         --dir ПАПКА        папка лаунчера (портативный Prism/MultiMC, другая .minecraft)\n\
         --java auto|leave|ПУТЬ  auto: найти Java 25 или скачать Temurin 25 (по умолчанию); leave: не трогать\n\
         --no-toolchain     без библиотеки MiracleToolChain\n\
         --horizon          с Event Horizon Extension\n\
         --fabric           с OPWGB и Miracle Embroidery (моды для Fabric)\n\
         --yes              не спрашивать подтверждения\n\
         --lang ru|en       язык\n\n\
         В Windows из cmd: start /wait miracle-hub.exe --list"
    } else {
        "With no arguments, the installer's window opens.\n\n\
         miracle-hub --about\n    this program's version, commit and SHA-256, to compare with the release page\n\
         miracle-hub --list\n    the launchers, their instances, and where MiracleLoader already is\n\
         miracle-hub --install --launcher prism|multimc --instance \"Name\" [--version 26.4.1]\n    \
         into an instance; if there's none by that name and --version is given, it's created\n\
         miracle-hub --install --launcher official --version 26.4.1\n    \
         into .minecraft: a version and a profile for the Minecraft Launcher (and launchers that read .minecraft, like TLauncher)\n\
         miracle-hub --uninstall --launcher ... (--instance \"Name\" | --version 26.4.1)\n\
         miracle-hub --repair --instance \"Name\"\n    \
         fix an instance from another machine: wrappers and Javas this one hasn't (--check: only show)\n\
         miracle-hub --share --instance \"Name\" [--out File.zip] [--saves]\n    \
         pack an instance for a friend: without this machine's Java, wrappers, logs (and worlds, without --saves)\n\
         miracle-hub --import File.zip\n    put an instance someone sent into the launcher (and fix it)\n\
         miracle-hub --releases\n    the versions on GitHub (from 1.52.1 on, which have SHA256SUMS)\n\
         miracle-hub --update [--launcher K] [--release V]\n    update every install older than this version\n\n\
         --release V        another version than the one inside: downloaded from GitHub, checked against SHA256SUMS\n\
         --dir FOLDER       the launcher's folder (a portable Prism/MultiMC, another .minecraft)\n\
         --java auto|leave|PATH  auto: find a Java 25 or download Temurin 25 (the default); leave: don't touch\n\
         --no-toolchain     without the MiracleToolChain library\n\
         --horizon          with Event Horizon Extension\n\
         --fabric           with OPWGB and Miracle Embroidery (Fabric mods)\n\
         --yes              don't ask before changing anything\n\
         --lang ru|en       language\n\n\
         On Windows, from cmd: start /wait miracle-hub.exe --list"
    };
    format!("{}\n\n{body}", Msg::new("title", &[&v]).text(lang))
}

fn list(a: &Args, lang: Lang) {
    let env = Env::current();
    let launchers: Vec<Launcher> = match &a.dir {
        Some(d) => detect::identify(d).into_iter().collect(),
        None => detect::detect(&env),
    };
    let launchers: Vec<Launcher> = launchers.into_iter().filter(|l| a.launcher.is_none_or(|k| k == l.kind)).collect();
    if launchers.is_empty() {
        println!("{}", Msg::new("launcher.none", &[]).text(lang));
    }
    for l in launchers {
        let flat = if l.flatpak { " (Flatpak)" } else { "" };
        println!("{}{flat}: {}", Msg::new(l.kind.msg_key(), &[]).text(lang), l.root.display());
        if l.kind.is_mmc() {
            for i in mmc::instances(&l.root) {
                let shown = if i.name != i.folder { format!("   (\"{}\")", i.name) } else { String::new() };
                let mut tags = vec![format!("Minecraft {}", i.minecraft.as_deref().unwrap_or("?"))];
                if let Some(v) = &i.miracle {
                    tags.push(Msg::new("instance.installed", &[v]).text(lang));
                }
                if let Some(o) = &i.other_loader {
                    tags.push(Msg::new("instance.other", &[o]).text(lang));
                }
                println!("  {}{shown}   [{}]", i.folder, tags.join(", "));
            }
        } else {
            for (mc, loader) in official::installed(&l.root) {
                println!("  {}   [MiracleLoader {loader}]", official::profile_name(&mc));
            }
        }
    }
}

fn pick_launcher(a: &Args) -> Result<Launcher> {
    if let Some(d) = &a.dir {
        let mut l = detect::identify(d).ok_or_else(|| Error(Msg::new("launcher.browse.bad", &[&d.display()])))?;
        if let Some(k) = a.launcher {
            // --launcher multimc --dir X: trust the user about which of the two it is.
            if k.is_mmc() == l.kind.is_mmc() {
                l.kind = k;
            }
        }
        return Ok(l);
    }
    let kind = a.launcher.unwrap_or(Kind::Prism);
    let env = Env::current();
    detect::detect(&env).into_iter().find(|l| l.kind == kind).ok_or_else(|| {
        let looked: Vec<String> = detect::candidates(&env)
            .into_iter()
            .filter(|(k, _, _)| *k == kind)
            .map(|(_, p, _)| p.display().to_string())
            .collect();
        Error(Msg::new("e.nolauncher", &[&Msg::new(kind.msg_key(), &[]), &looked.join(", ")]))
    })
}

fn act(a: &Args, mode: &str, lang: Lang) -> Result<i32> {
    let launcher = pick_launcher(a)?;
    let target = if launcher.kind == Kind::Official {
        let v = a.version.clone().unwrap_or_else(|| versions::SUPPORTED[0].to_string());
        if mode == "install" && !versions::is_supported(&v) {
            return Err(Error(Msg::new("e.version", &[&v, &versions::SUPPORTED.join(", ")])));
        }
        Target::Version(v)
    } else {
        let name = a.instance.clone().ok_or_else(|| Error(Msg::new("e.badname", &[])))?;
        match mmc::find_instance(&launcher.root, &name) {
            Ok(dir) => Target::Instance(dir),
            Err(e) if mode == "install" && e.0.key == "e.noinstance" && a.version.is_some() => {
                let v = a.version.clone().unwrap();
                if !versions::is_supported(&v) {
                    return Err(Error(Msg::new("e.version", &[&v, &versions::SUPPORTED.join(", ")])));
                }
                Target::NewInstance { name, minecraft: v }
            }
            Err(e) => return Err(e),
        }
    };
    let java = match a.java.as_deref() {
        None | Some("auto") => JavaChoice::Auto,
        Some("leave") | Some("none") => JavaChoice::Leave,
        Some(p) => JavaChoice::Path(PathBuf::from(p)),
    };
    let payload = payload_for(a, lang)?;
    let what = match &target {
        Target::Instance(d) => d.display().to_string(),
        Target::NewInstance { name, minecraft } => Msg::new("s.create", &[name, minecraft]).text(lang),
        Target::Version(v) => format!("{} ({})", official::profile_name(v), launcher.root.display()),
    };
    let verb = if mode == "install" { "btn.install" } else { "btn.uninstall" };
    println!("{}: MiracleLoader {} -> {what}", Msg::new(verb, &[]).text(lang), payload.version);
    if !a.yes && !confirm(lang) {
        return Ok(3);
    }
    let mut last_pct = u64::MAX;
    let mut events = |e: Event| match e {
        Event::Step(m) => println!("  {}", m.text(lang)),
        Event::Note(m) => println!("  ! {}", m.text(lang)),
        Event::Progress(d, t) if t > 0 => {
            let pct = d * 100 / t;
            if pct / 10 != last_pct / 10 || d == t {
                last_pct = pct;
                println!("    {pct}%");
            }
        }
        Event::Progress(..) => {}
    };
    if mode == "install" {
        let req =
            Request { launcher, target, extras: Extras { toolchain: a.toolchain, horizon: a.horizon, fabric: a.fabric }, java };
        let out = install(&req, &payload, &mut events)?;
        println!("{}", Msg::new("done.install", &[&out.name]).text(lang));
    } else {
        let (out, had) = uninstall(&launcher, &target, &payload, &mut events)?;
        let key = if had { "done.uninstall" } else { "done.nothing" };
        println!("{}", Msg::new(key, &[&out.name]).text(lang));
    }
    Ok(0)
}

/// The version inside, or `--release`'s, downloaded and checked.
fn payload_for(a: &Args, lang: Lang) -> Result<Payload> {
    let Some(v) = a.release.as_deref().filter(|v| *v != payload::VERSION) else { return Ok(Payload::embedded()) };
    let list = releases::list()?;
    let r = list.iter().find(|r| r.version == v).ok_or_else(|| {
        let known: Vec<&str> = list.iter().map(|r| r.version.as_str()).collect();
        Error(Msg::new("e.norelease", &[&v, &releases::FIRST_CHECKED, &known.join(", ")]))
    })?;
    let mut events = |e: Event| {
        if let Event::Step(m) = e {
            println!("  {}", m.text(lang))
        }
    };
    releases::payload(r, &releases::cache_dir(&Env::current()), &mut events)
}

/// An instance from another machine (--check, --repair, --import), one for another machine
/// (--share), and updating what's installed (--update).
fn received(a: &Args, mode: &str, lang: Lang) -> Result<i32> {
    let launcher = pick_launcher(a)?;
    let mut print = |e: Event| match e {
        Event::Step(m) => println!("  {}", m.text(lang)),
        Event::Note(m) => println!("  ! {}", m.text(lang)),
        Event::Progress(..) => {}
    };
    if mode == "update" {
        let payload = payload_for(a, lang)?;
        let old = releases::outdated(&releases::installed(&launcher), &payload.version);
        if old.is_empty() {
            println!("{}", Msg::new("done.uptodate", &[&payload.version]).text(lang));
            return Ok(0);
        }
        for i in &old {
            println!("  {}: {} -> {}", i.name, i.version, payload.version);
        }
        if !a.yes && !confirm(lang) {
            return Ok(3);
        }
        releases::update(&launcher, &old, &payload, &mut print)?;
        let names: Vec<&str> = old.iter().map(|i| i.name.as_str()).collect();
        println!("{}", Msg::new("done.update", &[&names.join(", ")]).text(lang));
        return Ok(0);
    }
    if launcher.kind == Kind::Official {
        return Err(Error(Msg::new("e.noinstance", &[&"--launcher official"])));
    }
    if mode == "import" {
        let zip = a.zip.clone().unwrap_or_default();
        let dir = repair::import(&launcher, &zip, &mut print)?;
        let name = mmc::read_instance(&dir)?.name;
        println!("{}", Msg::new("r.imported", &[&name]).text(lang));
        let problems = repair::check(&launcher, &dir);
        if !problems.is_empty() {
            println!("{}", Msg::new("r.found", &[&name]).text(lang));
            for p in &problems {
                println!("  - {}", p.msg().text(lang));
            }
            repair::fix(&launcher, &dir, &problems, &mut print)?;
            println!("{}", Msg::new("r.done", &[&name]).text(lang));
        }
        return Ok(0);
    }
    if launcher.kind == Kind::Official {
        return Err(Error(Msg::new("e.noinstance", &[&"--launcher official"])));
    }
    let name = a.instance.clone().ok_or_else(|| Error(Msg::new("e.badname", &[])))?;
    let dir = mmc::find_instance(&launcher.root, &name)?;
    let shown = mmc::read_instance(&dir)?.name;
    let mut events = |e: Event| match e {
        Event::Step(m) => println!("  {}", m.text(lang)),
        Event::Note(m) => println!("  ! {}", m.text(lang)),
        Event::Progress(..) => {}
    };
    if mode == "share" {
        let out = a.out.clone().unwrap_or_else(|| PathBuf::from(format!("{}.zip", mmc::folder_name(&shown))));
        let n = repair::share(&launcher, &dir, &out, a.saves, &mut events)?;
        println!("{}", Msg::new("r.shared", &[&out.display(), &n]).text(lang));
        return Ok(0);
    }
    let problems = repair::check(&launcher, &dir);
    if problems.is_empty() {
        println!("{}", Msg::new("r.none", &[&shown]).text(lang));
        return Ok(0);
    }
    println!("{}", Msg::new("r.found", &[&shown]).text(lang));
    for p in &problems {
        println!("  - {}", p.msg().text(lang));
    }
    if mode == "check" {
        return Ok(4);
    }
    let running = launcher_running(launcher.kind);
    if !running.is_empty() {
        return Err(Error(Msg::new("e.running", &[&Msg::new(launcher.kind.msg_key(), &[]), &running.join(", ")])));
    }
    if !a.yes && !confirm(lang) {
        return Ok(3);
    }
    repair::fix(&launcher, &dir, &problems, &mut events)?;
    println!("{}", Msg::new("r.done", &[&shown]).text(lang));
    Ok(0)
}

fn confirm(lang: Lang) -> bool {
    print!("{} ", if lang == Lang::Ru { "Продолжить? [y/N]" } else { "Go on? [y/N]" });
    let _ = std::io::stdout().flush();
    let mut line = String::new();
    let _ = std::io::stdin().lock().read_line(&mut line);
    matches!(line.trim().to_lowercase().as_str(), "y" | "yes" | "д" | "да")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn p(s: &[&str]) -> Args {
        parse(s.iter().map(|x| x.to_string()).collect()).unwrap()
    }

    #[test]
    fn arguments() {
        let a = p(&[
            "--install",
            "--launcher",
            "prism",
            "--instance",
            "X Y",
            "--version=26.4.1",
            "--java",
            "auto",
            "--yes",
            "--horizon",
        ]);
        assert_eq!(a.mode, Some("install"));
        assert_eq!(a.launcher, Some(Kind::Prism));
        assert_eq!(a.instance.as_deref(), Some("X Y"));
        assert_eq!(a.version.as_deref(), Some("26.4.1"));
        assert!(a.yes && a.toolchain && a.horizon && !a.fabric);
        assert!(parse(vec!["--bogus".into()]).is_err());
        assert!(parse(vec!["--launcher".into(), "curseforge".into()]).is_err());
        assert!(!p(&["--no-toolchain"]).toolchain);
    }
}
