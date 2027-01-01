//! The commands that are Java through and through, run by the Java tool itself on a Java 25:
//! `exhume`/`lacuna` read Fabric mods with OPWGB's own reader (what the game's translator runs,
//! so the two can never disagree), and `zandatsu` reads class files with the loader's Reach (the
//! same scan the loader labels mods with at startup). Same arguments, output and exit code.

use std::process::Command;

use miracle_core::error::{Fail, Res};

use crate::toolchain;

pub fn run(cmd: &str, args: &[String]) -> Res<i32> {
    let jar = toolchain::tool_jar()?;
    let java = toolchain::java(&format!("miracle {cmd}"))?;
    let mut c = Command::new(&java.java);
    c.arg("-jar").arg(&jar).arg(cmd).args(args);
    status(c, &java.java.display().to_string())
}

/// Runs a child with this terminal, and returns its exit code.
pub fn status(mut c: Command, what: &str) -> Res<i32> {
    match c.status() {
        Ok(s) => Ok(code_of(s)),
        Err(e) => Err(Fail::io(format!("couldn't start {what}: {}", miracle_core::error::reason(&e)))),
    }
}

pub fn code_of(s: std::process::ExitStatus) -> i32 {
    if let Some(c) = s.code() {
        return c;
    }
    #[cfg(unix)]
    {
        use std::os::unix::process::ExitStatusExt;
        if let Some(sig) = s.signal() {
            return 128 + sig;
        }
    }
    1
}
