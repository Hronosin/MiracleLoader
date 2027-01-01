//! The files each launcher gets, against golden copies in tests/golden (UPDATE_GOLDEN=1 rewrites
//! them), re-installing, uninstalling, and `miracle consecrate`'s own output for the same instance.

use miracle_installer::*;
use std::borrow::Cow;
use std::collections::BTreeMap;
use std::path::{Path, PathBuf};

fn tmp(name: &str) -> PathBuf {
    let p = Path::new(env!("CARGO_MANIFEST_DIR")).join("../target/test-tmp").join(format!("it-{name}-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&p);
    std::fs::create_dir_all(&p).unwrap();
    p
}

fn golden(name: &str, actual: &str) {
    let p = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/golden").join(name);
    if std::env::var_os("UPDATE_GOLDEN").is_some() {
        std::fs::create_dir_all(p.parent().unwrap()).unwrap();
        std::fs::write(&p, actual).unwrap();
        return;
    }
    let want = std::fs::read_to_string(&p).unwrap_or_else(|_| panic!("no golden file {}", p.display()));
    assert_eq!(actual, want, "{name} differs from its golden copy");
}

fn fake_payload() -> Payload {
    Payload {
        version: "9.9.9".into(),
        loader: Cow::Borrowed(b"LOADER"),
        toolchain: Some(Cow::Borrowed(b"TOOLCHAIN")),
        horizon: Some(Cow::Borrowed(b"HORIZON")),
        opwgb: Some(Cow::Borrowed(b"OPWGB")),
        embroidery: Some(Cow::Borrowed(b"EMBROIDERY")),
    }
}

/// Every file under a folder: relative path -> bytes.
fn tree(root: &Path) -> BTreeMap<String, Vec<u8>> {
    fn walk(root: &Path, d: &Path, out: &mut BTreeMap<String, Vec<u8>>) {
        for e in std::fs::read_dir(d).unwrap().flatten() {
            let p = e.path();
            if p.is_dir() {
                walk(root, &p, out);
            } else {
                let rel = p.strip_prefix(root).unwrap().to_string_lossy().replace('\\', "/");
                out.insert(rel, std::fs::read(&p).unwrap());
            }
        }
    }
    let mut out = BTreeMap::new();
    walk(root, root, &mut out);
    out
}

fn read(p: &Path) -> String {
    std::fs::read_to_string(p).unwrap()
}

const PRISM_PACK: &str = r#"{
    "components": [
        {
            "cachedName": "LWJGL 3",
            "cachedVersion": "3.4.3",
            "cachedVolatile": true,
            "dependencyOnly": true,
            "uid": "org.lwjgl3",
            "version": "3.4.3"
        },
        {
            "cachedName": "Minecraft",
            "cachedRequires": [
                {
                    "suggests": "3.4.3",
                    "uid": "org.lwjgl3"
                }
            ],
            "cachedVersion": "26.4.1",
            "important": true,
            "uid": "net.minecraft",
            "version": "26.4.1"
        }
    ],
    "formatVersion": 1
}
"#;

const PRISM_CFG: &str = "[General]\nAutomaticJava=true\nInstanceType=OneSix\nJavaPath=/old/java\nJavaSignature=abc\nJavaVersion=21.0.7\nJvmArgs=\nOverrideJavaArgs=false\nOverrideJavaLocation=false\nname=My World\n";

fn prism_instance(root: &Path, folder: &str, mc: &str) -> PathBuf {
    let i = root.join("instances").join(folder);
    std::fs::create_dir_all(i.join("minecraft")).unwrap();
    std::fs::write(i.join("mmc-pack.json"), PRISM_PACK.replace("26.4.1", mc)).unwrap();
    std::fs::write(i.join("instance.cfg"), PRISM_CFG).unwrap();
    i
}

fn quiet() -> impl FnMut(Event) {
    |_| {}
}

#[test]
fn prism_files() {
    let root = tmp("prism-files");
    let i = prism_instance(&root, "world", "26.4.1");
    let p = fake_payload();
    mmc::install(&i, &p, Extras { toolchain: true, horizon: true, fabric: true }, &mut quiet()).unwrap();
    golden("prism/mmc-pack.json", &read(&i.join("mmc-pack.json")));
    golden("prism/patch.json", &read(&i.join("patches/io.github.hronosin.miracle.json")));
    assert_eq!(read(&i.join("mmc-pack.json.bak")), PRISM_PACK);
    assert_eq!(std::fs::read(i.join("libraries/miracle-loader-9.9.9.jar")).unwrap(), b"LOADER");
    for (f, b) in [
        ("miracle-toolchain.jar", "TOOLCHAIN"),
        ("event-horizon.jar", "HORIZON"),
        ("opwgb.jar", "OPWGB"),
        ("miracle-embroidery.jar", "EMBROIDERY"),
    ] {
        assert_eq!(read(&i.join("minecraft/mods").join(f)), b);
    }
    mmc::set_java_path(&i, Kind::Prism, "C:/Users/Иван/AppData/Roaming/PrismLauncher/java/miracle-temurin-25-jre/bin/javaw.exe")
        .unwrap();
    golden("prism/instance.cfg", &read(&i.join("instance.cfg")));
    let _ = std::fs::remove_dir_all(root);
}

#[test]
fn prism_java_property_for_old_versions() {
    let root = tmp("prism-prop");
    let i = prism_instance(&root, "old", "1.21.11");
    std::fs::write(root.join("prismlauncher.cfg"), "[General]\nJvmArgs=-Xss2m\n").unwrap();
    mmc::set_java_property(&i, &mmc::global_cfg(&root, Kind::Prism), "../../../java/miracle-temurin-25-jre").unwrap();
    golden("prism/instance-1.21.11.cfg", &read(&i.join("instance.cfg")));
    // Twice: one property, not two.
    mmc::set_java_property(&i, &mmc::global_cfg(&root, Kind::Prism), "../../../java/miracle-temurin-25-jre").unwrap();
    assert_eq!(read(&i.join("instance.cfg")).matches("-Dmiracle.java").count(), 1);
    // Uninstall puts instance.cfg back byte for byte.
    mmc::uninstall(&i, &fake_payload(), &mut quiet()).unwrap();
    assert_eq!(read(&i.join("instance.cfg")), PRISM_CFG);
    assert!(!i.join(mmc::STATE_FILE).exists());
    let _ = std::fs::remove_dir_all(root);
}

#[test]
fn new_instances() {
    let root = tmp("new");
    std::fs::create_dir_all(root.join("instances")).unwrap();
    let a = mmc::create_instance(&root, Kind::Prism, "Мой мир: 26", "26.4.1", true).unwrap();
    assert_eq!(a.file_name().unwrap(), "Мой мир_ 26");
    golden("prism/new-instance.cfg", &read(&a.join("instance.cfg")));
    golden("prism/new-mmc-pack.json", &read(&a.join("mmc-pack.json")));
    let b = mmc::create_instance(&root, Kind::Prism, "Мой мир: 26", "26.4.1", false).unwrap();
    assert_eq!(b.file_name().unwrap(), "Мой мир_ 26 (2)");
    let m = mmc::create_instance(&root, Kind::MultiMC, "MMC", "1.21.11", false).unwrap();
    golden("multimc/new-instance.cfg", &read(&m.join("instance.cfg")));
    // The launchers read them back.
    let all = mmc::instances(&root);
    assert_eq!(all.len(), 3);
    assert!(all.iter().any(|i| i.name == "Мой мир: 26" && i.minecraft.as_deref() == Some("26.4.1")));
    assert_eq!(mmc::find_instance(&root, "мой МИР: 26").unwrap_err().0.key, "e.ambiguous");
    assert_eq!(mmc::find_instance(&root, "mmc").unwrap(), m);
    assert_eq!(mmc::find_instance(&root, "nope").unwrap_err().0.key, "e.noinstance");
    let _ = std::fs::remove_dir_all(root);
}

#[test]
fn reinstall_is_idempotent_and_uninstall_restores() {
    let root = tmp("idem");
    let i = prism_instance(&root, "w", "26.4.1");
    let before = tree(&i);
    let p = fake_payload();
    let all = Extras { toolchain: true, horizon: true, fabric: true };
    mmc::set_java_path(&i, Kind::Prism, "/j/bin/java").unwrap();
    mmc::install(&i, &p, all, &mut quiet()).unwrap();
    let once = tree(&i);
    mmc::set_java_path(&i, Kind::Prism, "/j/bin/java").unwrap();
    mmc::install(&i, &p, all, &mut quiet()).unwrap();
    let mut twice = tree(&i);
    // The backup is of the pack before this install: the second one backs up the first's result.
    twice.remove("mmc-pack.json.bak");
    let mut once_nb = once.clone();
    once_nb.remove("mmc-pack.json.bak");
    assert_eq!(once_nb, twice);
    // A newer loader replaces the older jar.
    let mut newer = p.clone();
    newer.version = "9.9.10".into();
    mmc::install(&i, &newer, all, &mut quiet()).unwrap();
    assert!(!i.join("libraries/miracle-loader-9.9.9.jar").exists());
    assert!(i.join("libraries/miracle-loader-9.9.10.jar").exists());
    assert_eq!(mmc::read_instance(&i).unwrap().miracle.as_deref(), Some("9.9.10"));

    // A mod the user changed stays.
    std::fs::write(i.join("minecraft/mods/opwgb.jar"), "MINE").unwrap();
    std::fs::write(i.join("minecraft/mods/other.jar"), "X").unwrap();
    assert!(mmc::uninstall(&i, &p, &mut quiet()).unwrap());
    let mut after = tree(&i);
    assert_eq!(after.remove("minecraft/mods/opwgb.jar").as_deref(), Some(&b"MINE"[..]));
    assert!(after.remove("minecraft/mods/other.jar").is_some());
    after.remove("mmc-pack.json.bak");
    let mut before_cmp = before.clone();
    let pack_after: serde_json::Value = serde_json::from_slice(&after.remove("mmc-pack.json").unwrap()).unwrap();
    let pack_before: serde_json::Value = serde_json::from_slice(&before_cmp.remove("mmc-pack.json").unwrap()).unwrap();
    assert_eq!(pack_after, pack_before);
    assert_eq!(after, before_cmp, "uninstall left the instance different");
    assert!(!mmc::uninstall(&i, &p, &mut quiet()).unwrap());
    let _ = std::fs::remove_dir_all(root);
}

#[test]
fn refuses_other_loaders() {
    let root = tmp("fabric");
    let i = prism_instance(&root, "f", "26.4.1");
    let pack = PRISM_PACK.replace(
        "        {\n            \"cachedName\": \"LWJGL 3\"",
        "        {\n            \"uid\": \"net.fabricmc.fabric-loader\",\n            \"version\": \"0.17\"\n        },\n        {\n            \"cachedName\": \"LWJGL 3\"",
    );
    std::fs::write(i.join("mmc-pack.json"), &pack).unwrap();
    let e = mmc::install(&i, &fake_payload(), Extras::default(), &mut quiet()).unwrap_err();
    assert_eq!(e.0.key, "e.loader");
    assert_eq!(read(&i.join("mmc-pack.json")), pack);
    let _ = std::fs::remove_dir_all(root);
}

#[test]
fn old_versions_get_no_libraries() {
    let root = tmp("old");
    let i = prism_instance(&root, "o", "1.20.1");
    let mut notes = Vec::new();
    mmc::install(&i, &fake_payload(), Extras { toolchain: true, horizon: true, fabric: true }, &mut |e| notes.push(e)).unwrap();
    assert!(notes.iter().any(|e| matches!(e, Event::Note(m) if m.key == "s.old")));
    assert!(std::fs::read_dir(i.join("minecraft/mods")).unwrap().next().is_none());
    let _ = std::fs::remove_dir_all(root);
}

const TIME: &str = "2027-01-01T12:00:00.000Z";

#[test]
fn official_empty_jar_of_1_52_0_goes() {
    let mc = tmp("official-old-jar");
    let id = "miracleloader-9.9.9-26.4.1";
    let dir = mc.join("versions").join(id);
    std::fs::create_dir_all(&dir).unwrap();
    std::fs::write(dir.join(format!("{id}.jar")), b"").unwrap();
    official::install(&mc, "26.4.1", &fake_payload(), Extras::default(), TIME, &mut quiet()).unwrap();
    assert!(!dir.join(format!("{id}.jar")).exists());
    // a real game jar the launcher put there stays
    std::fs::write(dir.join(format!("{id}.jar")), b"PK game").unwrap();
    official::install(&mc, "26.4.1", &fake_payload(), Extras::default(), TIME, &mut quiet()).unwrap();
    assert_eq!(std::fs::read(dir.join(format!("{id}.jar"))).unwrap(), b"PK game");
}

#[test]
fn official_files() {
    let mc = tmp("official");
    std::fs::write(
        mc.join("launcher_profiles.json"),
        "{\n  \"profiles\" : {\n    \"abc\" : {\n      \"name\" : \"\",\n      \"type\" : \"latest-release\",\n      \"lastVersionId\" : \"latest-release\"\n    }\n  },\n  \"settings\" : {\n    \"locale\" : \"ru_RU\"\n  },\n  \"version\" : 3\n}",
    )
    .unwrap();
    let p = fake_payload();
    let name = official::install(&mc, "26.4.1", &p, Extras::default(), TIME, &mut quiet()).unwrap();
    assert_eq!(name, "MiracleLoader 26.4.1");
    let id = "miracleloader-9.9.9-26.4.1";
    golden("official/version-26.4.1.json", &read(&mc.join("versions").join(id).join(format!("{id}.json"))));
    // no jar next to the JSON: TLauncher would start the game with an empty one (1.52.1)
    assert!(!mc.join("versions").join(id).join(format!("{id}.jar")).exists());
    assert_eq!(
        std::fs::read(mc.join("libraries/io/github/hronosin/miracle-loader/9.9.9/miracle-loader-9.9.9.jar")).unwrap(),
        b"LOADER"
    );
    assert_eq!(read(&mc.join("miracleloader/26.4.1/mods/miracle-toolchain.jar")), "TOOLCHAIN");
    // The icon is long; the golden copy has it cut.
    let profiles = read(&mc.join("launcher_profiles.json"));
    let profiles = profiles.replace(&official::icon_data_url(), "data:image/png;base64,ICON");
    let game = official::game_dir(&mc, "26.4.1").to_string_lossy().into_owned();
    let game_json = serde_json::to_string(&game).unwrap();
    golden("official/launcher_profiles.json", &profiles.replace(&game_json[1..game_json.len() - 1], "MC/miracleloader/26.4.1"));

    // 1.21.11: the launcher's Java 25; no Fabric bridge (Embroidery is made for 26.3 and newer).
    let mut notes = Vec::new();
    official::install(&mc, "1.21.11", &p, Extras { toolchain: true, horizon: true, fabric: true }, TIME, &mut |e| notes.push(e))
        .unwrap();
    assert_eq!(notes.iter().filter(|e| matches!(e, Event::Note(m) if m.key == "s.skip")).count(), 2);
    let mods: Vec<_> =
        std::fs::read_dir(mc.join("miracleloader/1.21.11/mods")).unwrap().map(|e| e.unwrap().file_name()).collect();
    assert_eq!(mods.len(), 2, "{mods:?}");
    assert!(!mc.join("miracleloader/1.21.11/mods/opwgb.jar").exists());
    let id2 = "miracleloader-9.9.9-1.21.11";
    golden("official/version-1.21.11.json", &read(&mc.join("versions").join(id2).join(format!("{id2}.json"))));
    assert_eq!(official::installed(&mc), vec![("1.21.11".into(), "9.9.9".into()), ("26.4.1".into(), "9.9.9".into())]);

    // Re-installing: the same files; a newer loader replaces the older version.
    let before = tree(&mc);
    official::install(&mc, "26.4.1", &p, Extras::default(), TIME, &mut quiet()).unwrap();
    assert_eq!(tree(&mc), before);
    let mut newer = p.clone();
    newer.version = "9.9.10".into();
    official::install(&mc, "26.4.1", &newer, Extras::default(), TIME, &mut quiet()).unwrap();
    assert!(!mc.join("versions").join(id).exists());
    // 1.21.11 still uses 9.9.9's jar; both stay.
    assert!(mc.join("libraries/io/github/hronosin/miracle-loader/9.9.9").is_dir());
    assert!(mc.join("libraries/io/github/hronosin/miracle-loader/9.9.10").is_dir());

    // Uninstall both: the launcher's own profile and settings stay, as does the game folder.
    official::uninstall(&mc, "26.4.1", &newer, &mut quiet()).unwrap();
    official::uninstall(&mc, "1.21.11", &p, &mut quiet()).unwrap();
    assert!(official::installed(&mc).is_empty());
    assert!(!mc.join("libraries/io").exists());
    let v: serde_json::Value = serde_json::from_str(&read(&mc.join("launcher_profiles.json"))).unwrap();
    assert_eq!(v["profiles"].as_object().unwrap().keys().collect::<Vec<_>>(), vec!["abc"]);
    assert_eq!(v["settings"]["locale"], "ru_RU");
    assert!(!mc.join("miracleloader/26.4.1/mods/miracle-toolchain.jar").exists());
    let _ = std::fs::remove_dir_all(mc);
}

#[test]
fn official_needs_a_minecraft_folder() {
    let d = tmp("official-none");
    let e = official::install(&d, "26.4.1", &fake_payload(), Extras::default(), TIME, &mut quiet()).unwrap_err();
    assert_eq!(e.0.key, "e.noprofiles");
    // A folder with versions/ but no profiles (a launcher that never ran): the file is made.
    std::fs::create_dir_all(d.join("versions")).unwrap();
    official::install(&d, "26.4.1", &fake_payload(), Extras::default(), TIME, &mut quiet()).unwrap();
    assert!(d.join("launcher_profiles.json").is_file());
    let _ = std::fs::remove_dir_all(d);
}

/// The installer and `miracle consecrate` give an instance the same files. Needs the Java build
/// (../../build/miracle.jar) and a Java 25 (JAVA_HOME); skipped, loudly, without them.
#[test]
fn same_as_consecrate() {
    let build = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../build");
    let java_home = std::env::var_os("JAVA_HOME").map(PathBuf::from);
    let (Some(jh), true) = (java_home, build.join("miracle.jar").is_file()) else {
        eprintln!("SKIPPED same_as_consecrate: no JAVA_HOME or no build/miracle.jar");
        return;
    };
    let root = tmp("consecrate");
    for side in ["java", "rust"] {
        prism_instance(&root.join(side), "world", "26.4.1");
    }
    let out = std::process::Command::new(jh.join("bin/java"))
        .arg("-jar")
        .arg(build.join("miracle.jar"))
        .args(["consecrate", "--prism"])
        .arg(root.join("java"))
        .arg("My World")
        .env("MIRACLE_PRISM_PROCESSES", "no-such-launcher")
        .output()
        .unwrap();
    assert!(out.status.success(), "consecrate failed: {}", String::from_utf8_lossy(&out.stderr));
    let payload = Payload::from_dir(&build, payload::VERSION).unwrap();
    let launcher = Launcher { kind: Kind::Prism, root: root.join("rust"), flatpak: false };
    let req = Request {
        launcher,
        target: Target::Instance(root.join("rust/instances/world")),
        extras: Extras::default(),
        java: JavaChoice::Leave,
    };
    std::env::set_var("MIRACLE_PRISM_PROCESSES", "no-such-launcher");
    install(&req, &payload, &mut quiet()).unwrap();
    let j = tree(&root.join("java/instances/world"));
    let r = tree(&root.join("rust/instances/world"));
    assert_eq!(j.keys().collect::<Vec<_>>(), r.keys().collect::<Vec<_>>());
    for (k, v) in &j {
        assert!(
            v == &r[k],
            "{k} differs:\n--- consecrate\n{}\n--- installer\n{}",
            String::from_utf8_lossy(v),
            String::from_utf8_lossy(&r[k])
        );
    }
    let _ = std::fs::remove_dir_all(root);
}
