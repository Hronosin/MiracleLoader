//! The youkai of boundaries has opinions about your errors (the Java tool's Yukari, line for
//! line: the same error gets the same remark, picked by Java's String.hashCode). MIRACLE_YUKARI=0
//! (or -Dmiracle.yukari=false; plainly, MIRACLE_REMARKS=0 or -Dmiracle.remarks=false) closes the gap.

use miracle_core::env;
use miracle_core::error::SilentKind;
use miracle_core::jstr;

const HERESY: [&str; 8] = [
    "Ara, ara. You've wandered to the wrong side of a boundary. It happens to the best of us. And to you.",
    "I could fix this with a single gap, but then you'd learn nothing. Read the line above, darling.",
    "Such a small mistake. I've slept through bigger ones. I've slept through most things, really.",
    "Ran would have noticed this already. Then again, Ran also does all my chores, so perhaps that's unfair.",
    "The line between 'working' and 'not working' is thinner than you think. I would know: I draw those lines.",
    "Even Reimu reads the error message. Eventually. After tea.",
    "Don't look at me like that. I only opened the gap; you're the one who walked through it.",
    "A thousand years of watching people type, and still nobody reads what the screen says. Charming.",
];

const SILENT: [&str; 2] = [
    "Files are only boundaries between bytes and nothing. Something on your machine is holding one shut.",
    "Your disk said no. Disks are like shrine maidens: stubborn, and usually right.",
];

const DEATH: [&str; 3] = [
    "Dying is only crossing a boundary, and this one has a way back: fix it and pray again. I'll be napping.",
    "Oh my, it fell over. The log above knows why; I only watched from a gap.",
    "Death in Gensokyo is rarely permanent. In Minecraft, even less. Read, fix, return.",
];

pub fn awake() -> bool {
    for v in [env::var("MIRACLE_YUKARI"), env::var("MIRACLE_REMARKS"), env::prop("miracle.yukari"), env::prop("miracle.remarks")]
        .into_iter()
        .flatten()
    {
        if v == "0" || v.eq_ignore_ascii_case("false") {
            return false;
        }
    }
    true
}

pub fn on_heresy(message: &str) -> String {
    pick(&HERESY, message)
}

pub fn on_files(kind: SilentKind, seed: &str) -> String {
    match kind {
        SilentKind::NotEmpty => {
            "Deleted and not deleted at the same time? That's my trick. On Windows, OneDrive does it without asking.".into()
        }
        SilentKind::Denied => {
            "A locked door. How quaint. I'd simply go around it, but you'll have to close whatever is holding it.".into()
        }
        SilentKind::Other => pick(&SILENT, seed),
    }
}

/// Her remark on a death: a known cause if there is one.
pub fn on_death(cause: Option<crate::runner::Cause>, code: i32) -> String {
    use crate::runner::Cause::*;
    match cause {
        None => pick(&DEATH, &code.to_string()),
        Some(NoGraphics) => "No OpenGL here. Are you in a box inside a box? A virtual machine, a remote desktop... I adore nested boundaries, but the game needs a real window to a real GPU.".into(),
        Some(NoDisplay) => "A window with no world to open onto. Even I need somewhere to put a gap.".into(),
        Some(PortTaken) => "Someone is already sitting at that port. Another server, perhaps one you forgot. Look behind you.".into(),
        Some(NoMemory) => "It tried to carry more than it could hold. Relatable. Give it more memory; I'll give it my sympathy.".into(),
    }
}

/// "  Yukari, from a gap: ..." ready to print, or None while she sleeps.
pub fn says(remark: Option<&str>) -> Option<String> {
    match remark {
        Some(r) if awake() => Some(format!("  Yukari, from a gap: \"{r}\"")),
        _ => None,
    }
}

fn pick(pool: &[&str], seed: &str) -> String {
    pool[jstr::floor_mod(jstr::hash_code(seed) as i64, pool.len() as i64) as usize].to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn same_error_same_remark() {
        // as the Java tool picks: Math.floorMod("...".hashCode(), 8)
        let m = "'smite' is not in the scripture. Try: miracle help";
        assert_eq!(on_heresy(m), HERESY[jstr::floor_mod(jstr::hash_code(m) as i64, 8) as usize]);
        assert_eq!(on_heresy(m), on_heresy(m));
    }
}
