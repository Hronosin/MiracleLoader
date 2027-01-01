//! `miracle messages` (alias `todo`): TODO, FIXME, HACK and XXX comments, read Elden Ring style.

use std::path::{Path, PathBuf};

use miracle_core::error::{Fail, Res};
use miracle_core::jstr;
use regex::Regex;

use crate::files::{self, relativize};
use crate::project;

pub fn run(dir: &Path) -> Res<i32> {
    let root = project_or_here(dir)?;
    let note = Regex::new(r"(?://|/?\*+|#)[ \t\n\x0B\f\r]*(TODO|FIXME|HACK|XXX)\b[:\t\n\x0B\f\r ]*(.*)").unwrap();
    let tail = Regex::new(r"([ \t\n\x0B\f\r]*(/\*+|\*+/))+[ \t\n\x0B\f\r]*$").unwrap();
    let mut found = Vec::new();
    let build = root.join("build");
    let run = root.join("run");
    for f in crate::rituals::java_files(&root)? {
        if f.starts_with(&build) || f.starts_with(&run) {
            continue;
        }
        let text = files::read(&f)?;
        for (i, line) in java_lines(&text).iter().enumerate() {
            if let Some(m) = note.captures(line) {
                let text = jstr::strip(&tail.replace(&m[2], "")).to_string();
                found.push(format!(
                    "{}\n      {}:{}   Appraised: {}",
                    phrase(&m[1], if text.is_empty() { "something" } else { &text }),
                    relativize(&root, &f),
                    i + 1,
                    appraisal(&text)
                ));
            }
        }
    }
    if found.is_empty() {
        println!("No messages on the ground. Either the code is perfect, or nobody left notes. Likely the latter.");
        return Ok(0);
    }
    println!("{} message(s) left by past Tarnished:", found.len());
    for m in &found {
        println!("  {m}");
    }
    Ok(0)
}

/// Files.readAllLines: split at \n, \r\n or \r, no empty last line.
pub fn java_lines(text: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut chars = text.chars().peekable();
    while let Some(c) = chars.next() {
        match c {
            '\n' => out.push(std::mem::take(&mut cur)),
            '\r' => {
                if chars.peek() == Some(&'\n') {
                    chars.next();
                }
                out.push(std::mem::take(&mut cur));
            }
            c => cur.push(c),
        }
    }
    if !cur.is_empty() {
        out.push(cur);
    }
    out
}

fn project_or_here(dir: &Path) -> Res<PathBuf> {
    match project::find(dir) {
        Ok(p) => Ok(p.dir),
        Err(Fail::Heresy(_)) => Ok(files::normalize(&files::absolute(dir))),
        Err(e) => Err(e),
    }
}

fn phrase(tag: &str, text: &str) -> String {
    match tag {
        "TODO" => format!("Try {text}"),
        "FIXME" => format!("Be wary of {text}"),
        "HACK" => format!("Could this be a hack? {text}"),
        _ => format!("{text} ahead"),
    }
}

fn appraisal(text: &str) -> i64 {
    jstr::floor_mod(jstr::hash_code(text) as i64, 97) + 3
}
