//! `miracle scriptorium` (alias `ide`): project files for IntelliJ IDEA (.idea/), VS Code and
//! Eclipse (.project, .classpath, .vscode/), with the class path bake compiles against.
//! Run configurations start the toolchain: IntelliJ's run the Java tool's miracle.jar when it's
//! there (as the Java tool writes them), else this binary; VS Code's tasks run this binary.

use std::path::{Path, PathBuf};

use indexmap::IndexMap;
use miracle_core::error::{At, Res};
use miracle_core::json::{self, Json};
use miracle_core::mojang;

use crate::project::Project;
use crate::{builder, files, heresy, toolchain};

const IGNORED: [&str; 6] = [".idea/", "*.iml", ".project", ".classpath", ".settings/", ".vscode/"];

struct Lib {
    name: String,
    jar: PathBuf,
    sources: Option<PathBuf>,
}

fn lib(name: &str, jar: PathBuf) -> Lib {
    let n = files::name(&jar);
    let src = jar.with_file_name(match n.strip_suffix(".jar") {
        Some(b) => format!("{b}-sources.jar"),
        None => n.clone(),
    });
    Lib { name: name.to_string(), sources: src.is_file().then_some(src), jar }
}

fn strip_jar(n: &str) -> String {
    n.strip_suffix(".jar").unwrap_or(n).to_string()
}

pub fn run(p: &Project, mut idea: bool, mut eclipse: bool) -> Res<i32> {
    if !idea && !eclipse {
        idea = true;
        eclipse = true;
    }
    let primary = mojang::version(&p.minecraft)?;
    if primary.obfuscated() {
        return heresy(format!("minecraft = \"{}\" is obfuscated; write against 26.1 or newer.", p.minecraft));
    }
    let mut libs = vec![lib("MiracleLoader", toolchain::loader_jar()?)];
    if p.uses_toolchain() {
        libs.push(lib("MiracleToolChain library", toolchain::toolchain_jar()?));
    }
    if p.uses_horizon() {
        let n = if p.horizon_experimental() { "Event Horizon Extension (experimental)" } else { "Event Horizon Extension" };
        libs.push(lib(n, toolchain::horizon_jar(p.horizon_experimental())?));
    }
    for other in &p.against {
        libs.push(lib(&strip_jar(&files::name(other)), other.clone()));
    }
    libs.push(Lib { name: format!("Minecraft {}", primary.id), jar: mojang::client_jar(&primary)?, sources: None });
    for l in mojang::compile_libraries(&primary)? {
        libs.push(lib(&strip_jar(&files::name(&l)), l));
    }
    let mut fallbacks: IndexMap<String, PathBuf> = IndexMap::new();
    let fb = p.dir.join("fallback");
    if fb.is_dir() {
        for d in files::list(&fb)?.into_iter().filter(|d| d.is_dir()) {
            let v = files::name(&d);
            fallbacks.insert(v.clone(), builder::api(&mojang::version(&v)?)?);
        }
    }
    let launcher = Launcher::find();
    if idea {
        write_idea(p, &libs, &fallbacks, &launcher)?;
    }
    if eclipse {
        write_eclipse(p, &libs, &launcher)?;
    }
    ignore(&p.dir)?;

    println!("The scriptorium is ready for {} (Minecraft {}, {} jars on the class path).", p.name, primary.id, libs.len());
    if idea {
        println!("  IntelliJ IDEA : open this folder. Run configurations: Bake, Pray (client), Pray (server).");
        if !fallbacks.is_empty() {
            println!("                  fallbacks are modules of their own: {}", fallbacks.keys().cloned().collect::<Vec<_>>().join(", "));
        }
    }
    if eclipse {
        println!("  VS Code       : open this folder with the Extension Pack for Java. Tasks: miracle: bake, pray client, pray server.");
        println!("  Eclipse       : File > Import > Existing Projects into Workspace.");
        if !fallbacks.is_empty() {
            println!("                  (fallbacks aren't part of this project there; IntelliJ has them)");
        }
    }
    println!("These files point into this machine's caches: they're in .gitignore. Run 'miracle scriptorium' again after changing minecraft or moving the toolchain.");
    Ok(0)
}

/// How the IDEs start the toolchain.
struct Launcher {
    /// the Java tool's jar, for IntelliJ's JarApplication (as the Java tool writes it)
    jar: Option<PathBuf>,
    /// this binary
    exe: PathBuf,
}

impl Launcher {
    fn find() -> Launcher {
        Launcher { jar: toolchain::tool_jar().ok(), exe: toolchain::self_exe() }
    }
}

fn slashes(p: &Path) -> String {
    files::normalize(&files::absolute(p)).display().to_string().replace('\\', "/")
}

fn file(p: &Path) -> String {
    format!("file://{}", slashes(p))
}

fn jar_url(p: &Path) -> String {
    format!("jar://{}!/", slashes(p))
}

fn attr(s: &str) -> String {
    s.replace('&', "&amp;").replace('"', "&quot;").replace('<', "&lt;").replace('>', "&gt;")
}

fn write_idea(p: &Project, libs: &[Lib], fallbacks: &IndexMap<String, PathBuf>, launcher: &Launcher) -> Res<()> {
    let idea = p.dir.join(".idea");
    let rc = idea.join("runConfigurations");
    std::fs::create_dir_all(&rc).at(&rc)?;
    let main = &p.id;
    files::write(
        &idea.join("misc.xml"),
        &format!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>
<project version=\"4\">
  <component name=\"ProjectRootManager\" version=\"2\" languageLevel=\"JDK_25\" project-jdk-name=\"25\" project-jdk-type=\"JavaSDK\">
    <output url=\"{}\" />
  </component>
</project>
",
            attr(&file(&p.dir.join("build").join("idea")))
        ),
    )?;
    let mut modules = module_line(&idea.join(format!("{main}.iml")));
    for v in fallbacks.keys() {
        modules.push_str(&module_line(&idea.join(format!("fallback-{v}.iml"))));
    }
    files::write(
        &idea.join("modules.xml"),
        &format!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>
<project version=\"4\">
  <component name=\"ProjectModuleManager\">
    <modules>
{modules}    </modules>
  </component>
</project>
"
        ),
    )?;
    let mut content = format!("    <content url=\"{}\">\n", attr(&file(&p.dir)));
    content.push_str(&source_folder(&p.dir.join("src"), false));
    content.push_str(&source_folder(&p.dir.join("resources"), true));
    for ex in ["build", "run", ".idea"] {
        content.push_str(&format!("      <excludeFolder url=\"{}\" />\n", attr(&file(&p.dir.join(ex)))));
    }
    content.push_str("    </content>\n");
    files::write(&idea.join(format!("{main}.iml")), &module(&content, libs.iter().collect(), &[]))?;
    for (v, api) in fallbacks {
        let dir = p.dir.join("fallback").join(v);
        let c = format!("    <content url=\"{}\">\n{}    </content>\n", attr(&file(&dir)), source_folder(&dir.join("src"), false));
        let readable = Lib { name: format!("Minecraft {v} (readable API)"), jar: api.clone(), sources: None };
        let mut fl: Vec<&Lib> = libs.iter().filter(|l| !l.name.starts_with("Minecraft ")).collect();
        fl.push(&readable);
        files::write(&idea.join(format!("fallback-{v}.iml")), &module(&c, fl, &[main.as_str()]))?;
    }
    run_config(&idea, "Bake", launcher, "bake")?;
    run_config(&idea, "Pray (client)", launcher, "pray client")?;
    run_config(&idea, "Pray (server)", launcher, "pray server")?;
    Ok(())
}

fn module_line(iml: &Path) -> String {
    let f = attr(&slashes(iml));
    format!("      <module fileurl=\"file://{f}\" filepath=\"{f}\" />\n")
}

fn source_folder(dir: &Path, resources: bool) -> String {
    format!(
        "      <sourceFolder url=\"{}\"{} />\n",
        attr(&file(dir)),
        if resources { " type=\"java-resource\"" } else { " isTestSource=\"false\"" }
    )
}

fn module(content: &str, libs: Vec<&Lib>, depends_on: &[&str]) -> String {
    let mut sb = String::from("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<module type=\"JAVA_MODULE\" version=\"4\">\n");
    sb.push_str("  <component name=\"NewModuleRootManager\" inherit-compiler-output=\"true\">\n    <exclude-output />\n");
    sb.push_str(content);
    sb.push_str("    <orderEntry type=\"inheritedJdk\" />\n    <orderEntry type=\"sourceFolder\" forTests=\"false\" />\n");
    for m in depends_on {
        sb.push_str(&format!("    <orderEntry type=\"module\" module-name=\"{}\" />\n", attr(m)));
    }
    for l in libs {
        sb.push_str(&format!("    <orderEntry type=\"module-library\">\n      <library name=\"{}\">\n", attr(&l.name)));
        sb.push_str(&format!("        <CLASSES>\n          <root url=\"{}\" />\n        </CLASSES>\n", attr(&jar_url(&l.jar))));
        sb.push_str("        <JAVADOC />\n");
        match &l.sources {
            Some(s) => sb.push_str(&format!("        <SOURCES>\n          <root url=\"{}\" />\n        </SOURCES>\n", attr(&jar_url(s)))),
            None => sb.push_str("        <SOURCES />\n"),
        }
        sb.push_str("      </library>\n    </orderEntry>\n");
    }
    sb.push_str("  </component>\n</module>\n");
    sb
}

fn config_file_name(name: &str) -> String {
    let mut s = String::new();
    let mut in_run = false;
    for c in name.chars() {
        if c.is_ascii_alphanumeric() {
            s.push(c);
            in_run = false;
        } else if !in_run {
            s.push('_');
            in_run = true;
        }
    }
    let s = s.strip_prefix('_').unwrap_or(&s).to_string();
    let s = s.strip_suffix('_').unwrap_or(&s).to_string();
    format!("{s}.xml")
}

fn run_config(idea: &Path, name: &str, launcher: &Launcher, args: &str) -> Res<()> {
    let body = match &launcher.jar {
        Some(jar) => format!(
            "<component name=\"ProjectRunConfigurationManager\">
  <configuration default=\"false\" name=\"{}\" type=\"JarApplication\">
    <option name=\"JAR_PATH\" value=\"{}\" />
    <option name=\"PROGRAM_PARAMETERS\" value=\"{}\" />
    <option name=\"WORKING_DIRECTORY\" value=\"$PROJECT_DIR$\" />
    <option name=\"ALTERNATIVE_JRE_PATH_ENABLED\" value=\"false\" />
    <method v=\"2\" />
  </configuration>
</component>
",
            attr(name),
            attr(&slashes(jar)),
            attr(args)
        ),
        // no Java tool beside this one: a shell configuration running the binary
        None => format!(
            "<component name=\"ProjectRunConfigurationManager\">
  <configuration default=\"false\" name=\"{}\" type=\"ShConfigurationType\">
    <option name=\"SCRIPT_TEXT\" value=\"\" />
    <option name=\"INDEPENDENT_SCRIPT_PATH\" value=\"true\" />
    <option name=\"SCRIPT_PATH\" value=\"{}\" />
    <option name=\"SCRIPT_OPTIONS\" value=\"\" />
    <option name=\"PROGRAM_PARAMETERS\" value=\"{}\" />
    <option name=\"INDEPENDENT_SCRIPT_WORKING_DIRECTORY\" value=\"true\" />
    <option name=\"SCRIPT_WORKING_DIRECTORY\" value=\"$PROJECT_DIR$\" />
    <option name=\"INDEPENDENT_INTERPRETER_PATH\" value=\"true\" />
    <option name=\"INTERPRETER_PATH\" value=\"\" />
    <option name=\"EXECUTE_SCRIPT_FILE\" value=\"true\" />
    <method v=\"2\" />
  </configuration>
</component>
",
            attr(name),
            attr(&slashes(&launcher.exe)),
            attr(args)
        ),
    };
    files::write(&idea.join("runConfigurations").join(config_file_name(name)), &body)
}

fn write_eclipse(p: &Project, libs: &[Lib], launcher: &Launcher) -> Res<()> {
    files::write(
        &p.dir.join(".project"),
        &format!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>
<projectDescription>
  <name>{}</name>
  <comment>Made by miracle scriptorium</comment>
  <projects></projects>
  <buildSpec>
    <buildCommand>
      <name>org.eclipse.jdt.core.javabuilder</name>
      <arguments></arguments>
    </buildCommand>
  </buildSpec>
  <natures>
    <nature>org.eclipse.jdt.core.javanature</nature>
  </natures>
</projectDescription>
",
            attr(&p.id)
        ),
    )?;
    let mut cp = String::from("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<classpath>\n  <classpathentry kind=\"src\" path=\"src\"/>\n");
    if p.dir.join("resources").is_dir() {
        cp.push_str("  <classpathentry kind=\"src\" path=\"resources\"/>\n");
    }
    cp.push_str("  <classpathentry kind=\"con\" path=\"org.eclipse.jdt.launching.JRE_CONTAINER/org.eclipse.jdt.internal.debug.ui.launcher.StandardVMType/JavaSE-25\"/>\n");
    for l in libs {
        cp.push_str(&format!("  <classpathentry kind=\"lib\" path=\"{}\"", attr(&slashes(&l.jar))));
        if let Some(s) = &l.sources {
            cp.push_str(&format!(" sourcepath=\"{}\"", attr(&slashes(s))));
        }
        cp.push_str("/>\n");
    }
    cp.push_str("  <classpathentry kind=\"output\" path=\"build/eclipse\"/>\n</classpath>\n");
    files::write(&p.dir.join(".classpath"), &cp)?;
    files::write(
        &p.dir.join(".settings").join("org.eclipse.jdt.core.prefs"),
        "eclipse.preferences.version=1
org.eclipse.jdt.core.compiler.codegen.targetPlatform=25
org.eclipse.jdt.core.compiler.compliance=25
org.eclipse.jdt.core.compiler.release=enabled
org.eclipse.jdt.core.compiler.source=25
",
    )?;
    let vscode = p.dir.join(".vscode");
    files::write(&vscode.join("extensions.json"), &json::write(&Json::object([("recommendations", Json::Arr(vec![Json::str_("vscjava.vscode-java-pack")]))])))?;
    let mut tasks = Vec::new();
    for (label, args) in [("bake", "bake"), ("pray client", "pray client"), ("pray server", "pray server")] {
        let mut task: IndexMap<String, Json> = IndexMap::new();
        task.insert("label".into(), Json::str_(format!("miracle: {label}")));
        task.insert("type".into(), Json::str_("process"));
        task.insert("command".into(), Json::str_(launcher.exe.display().to_string()));
        task.insert("args".into(), Json::Arr(args.split(' ').map(Json::str_).collect()));
        task.insert("options".into(), Json::object([("cwd", Json::str_("${workspaceFolder}"))]));
        task.insert("problemMatcher".into(), Json::Arr(vec![]));
        if label == "bake" {
            task.insert("group".into(), Json::object([("kind", Json::str_("build")), ("isDefault", Json::Bool(true))]));
        }
        tasks.push(Json::Obj(task));
    }
    files::write(&vscode.join("tasks.json"), &json::write(&Json::object([("version", Json::str_("2.0.0")), ("tasks", Json::Arr(tasks))])))
}

/// Adds the IDE files to the project's .gitignore: they hold this machine's paths.
fn ignore(dir: &Path) -> Res<()> {
    let gi = dir.join(".gitignore");
    let old = if gi.is_file() { files::read(&gi)? } else { String::new() };
    let have: Vec<String> = crate::messages::java_lines(&old);
    let add: String = IGNORED.iter().filter(|i| !have.iter().any(|h| h == *i)).map(|i| format!("{i}\n")).collect();
    if !add.is_empty() {
        let sep = if old.is_empty() || old.ends_with('\n') { "" } else { "\n" };
        files::write(&gi, &format!("{old}{sep}# IDE files (miracle scriptorium)\n{add}"))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn config_names() {
        assert_eq!(config_file_name("Pray (client)"), "Pray_client.xml");
        assert_eq!(config_file_name("Bake"), "Bake.xml");
    }
}
