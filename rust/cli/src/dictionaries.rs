//! `miracle dictionary <version|pattern>...` (alias `mappings`): fetches what baking needs.

use miracle_core::error::Res;
use miracle_core::{mojang, targets};

use crate::files::{self, human};
use crate::Args;

pub fn run(mut args: Args) -> Res<i32> {
    if args.flag("--list") || args.0.is_empty() {
        return list();
    }
    let versions = targets::expand(&args.0)?;
    for v in &versions {
        let mv = mojang::version(v)?;
        let d = mojang::dictionary(&mv)?;
        println!("  {v}{}  {}", if mv.obfuscated() { "  obfuscated, with mappings" } else { "  unobfuscated" }, d.display());
    }
    println!("{} dictionar{} ready.", versions.len(), if versions.len() == 1 { "y" } else { "ies" });
    Ok(0)
}

fn list() -> Res<i32> {
    let root = mojang::dictionaries();
    if !root.is_dir() {
        println!("No dictionaries yet. They arrive on the first bake, or: miracle dictionary 26.* 1.21.11");
        return Ok(0);
    }
    let mut dirs: Vec<_> = files::list(&root)?.into_iter().filter(|d| d.join("client.jar").is_file()).collect();
    dirs.sort_by(|a, b| targets::compare(&files::name(b), &files::name(a)));
    for d in &dirs {
        let obf = d.join("mappings.txt").is_file();
        println!("  {}{}  ({})", files::name(d), if obf { "  obfuscated" } else { "" }, human(files::size(d)?));
    }
    if dirs.is_empty() {
        println!("No dictionaries yet.");
    }
    Ok(0)
}
