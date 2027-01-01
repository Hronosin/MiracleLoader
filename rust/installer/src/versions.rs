//! Minecraft versions: which ones the installer offers, and what each needs.

use std::cmp::Ordering;

/// The versions MiracleLoader runs mods on: every 26.x release (unobfuscated) and 1.21.11, the
/// oldest MiracleToolChain and the example mods are baked for. Newest first: the first is the default.
pub const SUPPORTED: &[&str] = &["26.4.1", "26.4", "26.3", "26.2", "26.1.2", "26.1.1", "26.1", "1.21.11"];

/// The oldest version the libraries (MiracleToolChain, Event Horizon, OPWGB, Embroidery) run on.
pub const LIBRARY_FLOOR: &str = "1.21.11";

pub fn is_supported(v: &str) -> bool {
    SUPPORTED.contains(&v)
}

/// A release id like 1.21.11 or 26.4.1 (snapshots and pre-releases are not).
pub fn is_release(v: &str) -> bool {
    !v.is_empty() && v.split('.').all(|p| !p.is_empty() && p.chars().all(|c| c.is_ascii_digit()))
}

/// Compares release ids part by part (1.21.11 < 26.1 < 26.1.1).
pub fn compare(a: &str, b: &str) -> Ordering {
    let pa: Vec<u64> = a.split('.').map(|p| p.parse().unwrap_or(0)).collect();
    let pb: Vec<u64> = b.split('.').map(|p| p.parse().unwrap_or(0)).collect();
    for i in 0..pa.len().max(pb.len()) {
        let o = pa.get(i).unwrap_or(&0).cmp(pb.get(i).unwrap_or(&0));
        if o != Ordering::Equal {
            return o;
        }
    }
    Ordering::Equal
}

/// Unobfuscated: 26.x and newer.
pub fn is_unobfuscated(v: &str) -> bool {
    is_release(v) && compare(v, "26") != Ordering::Less
}

/// Too old for the libraries (a release older than 1.21.11); anything unreadable is not.
pub fn below_library_floor(v: &str) -> bool {
    is_release(v) && compare(v, LIBRARY_FLOOR) == Ordering::Less
}

/// The Java major the game itself asks for (Mojang's `javaVersion`): 25 for 26.x, 21 from 1.20.5,
/// 17 from 1.18, 16 for 1.17, 8 before.
pub fn game_java(v: &str) -> u32 {
    if !is_release(v) || compare(v, "26") != Ordering::Less {
        25
    } else if compare(v, "1.20.5") != Ordering::Less {
        21
    } else if compare(v, "1.18") != Ordering::Less {
        17
    } else if compare(v, "1.17") != Ordering::Less {
        16
    } else {
        8
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn order() {
        assert_eq!(compare("1.21.11", "26.1"), Ordering::Less);
        assert_eq!(compare("26.1", "26.1.0"), Ordering::Equal);
        assert_eq!(compare("26.4.1", "26.4"), Ordering::Greater);
        assert!(below_library_floor("1.20.1"));
        assert!(!below_library_floor("1.21.11"));
        assert!(!below_library_floor("?"));
        assert!(is_unobfuscated("26.1") && !is_unobfuscated("1.21.11"));
    }

    #[test]
    fn java() {
        assert_eq!(game_java("26.4.1"), 25);
        assert_eq!(game_java("1.21.11"), 21);
        assert_eq!(game_java("1.18.2"), 17);
        assert_eq!(game_java("1.12.2"), 8);
    }

    #[test]
    fn supported_newest_first() {
        for w in SUPPORTED.windows(2) {
            assert_eq!(compare(w[0], w[1]), Ordering::Greater);
        }
    }
}
