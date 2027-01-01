//! What `targets` in miracle.project.toml can say: "26.2", "26.*", ">=1.21.11", "latest";
//! patterns expanded against Mojang's list of releases.

use std::cmp::Ordering;

use crate::error::{Fail, Res};
use crate::json;
use crate::jstr;
use crate::mojang;

pub fn is_pattern(t: &str) -> bool {
    t == "latest" || t.ends_with(".*") || t.starts_with(">=")
}

/// Every version the entries mean, newest first, each once.
pub fn expand(entries: &[String]) -> Res<Vec<String>> {
    expand_with(entries, &releases, &mojang::latest_release)
}

pub fn expand_with(entries: &[String], releases: &dyn Fn() -> Res<Vec<String>>, latest: &dyn Fn() -> Res<String>) -> Res<Vec<String>> {
    let mut out: Vec<String> = Vec::new();
    let add = |v: String, out: &mut Vec<String>| {
        if !out.contains(&v) {
            out.push(v);
        }
    };
    let mut known: Option<Vec<String>> = None;
    for raw in entries {
        let t = jstr::strip(raw).to_string();
        if !is_pattern(&t) {
            add(t, &mut out);
            continue;
        }
        if known.is_none() {
            known = Some(releases()?);
        }
        let rel = known.as_ref().unwrap();
        let mut hit = Vec::new();
        if t == "latest" {
            hit.push(latest()?);
        } else if let Some(prefix) = t.strip_suffix('*') {
            hit.extend(rel.iter().filter(|v| v.starts_with(prefix)).cloned());
        } else {
            let min = jstr::strip(&t[2..]).to_string();
            hit.extend(rel.iter().filter(|v| compare(v, &min) != Ordering::Less).cloned());
        }
        if hit.is_empty() {
            return Err(Fail::Heresy(format!("targets: '{t}' matches no Minecraft release")));
        }
        for h in hit {
            add(h, &mut out);
        }
    }
    // a stable sort, newest first (Java's List.sort with a reversed comparator)
    out.sort_by(|a, b| compare(b, a));
    Ok(out)
}

/// Release ids from Mojang's list.
pub fn releases() -> Res<Vec<String>> {
    let m = json::parse(&mojang::manifest()?).map_err(|e| Fail::io(e.0))?;
    Ok(m.arr_at(&["versions"]).iter().filter(|v| v.str(&["type"]).as_deref() == Some("release")).filter_map(|v| v.str(&["id"])).collect())
}

/// 1.21.11 < 26.1 < 26.1.2 < 26.2; missing parts count as 0, words as 0.
pub fn compare(a: &str, b: &str) -> Ordering {
    let x = split(a);
    let y = split(b);
    for i in 0..x.len().max(y.len()) {
        let p = x.get(i).map(|s| number(s)).unwrap_or(0);
        let q = y.get(i).map(|s| number(s)).unwrap_or(0);
        if p != q {
            return p.cmp(&q);
        }
    }
    Ordering::Equal
}

/// `s.split("[.-]")`: Java drops the empty strings at the end.
fn split(s: &str) -> Vec<&str> {
    let mut parts: Vec<&str> = s.split(['.', '-']).collect();
    while parts.len() > 1 && parts.last() == Some(&"") {
        parts.pop();
    }
    if parts == [""] && !s.is_empty() {
        return vec![];
    }
    parts
}

fn number(s: &str) -> i64 {
    // Long.parseLong: an optional sign, then digits
    let d = s.strip_prefix(['+', '-']).unwrap_or(s);
    if d.is_empty() || !d.bytes().all(|c| c.is_ascii_digit()) {
        return 0;
    }
    s.parse().unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn rel() -> Res<Vec<String>> {
        Ok(["26.4.1", "26.4", "26.3", "26.2", "26.1.2", "26.1", "1.21.11", "1.21.10", "1.20"].map(String::from).to_vec())
    }

    #[test]
    fn ordering() {
        assert_eq!(compare("1.21.11", "26.1"), Ordering::Less);
        assert_eq!(compare("26.1", "26.1.0"), Ordering::Equal);
        assert_eq!(compare("26.1.2", "26.2"), Ordering::Less);
        assert_eq!(compare("26.4-rc1", "26.4"), Ordering::Equal);
    }

    #[test]
    fn patterns() {
        let s = |v: &[&str]| v.iter().map(|x| x.to_string()).collect::<Vec<_>>();
        let latest = || Ok("26.4.1".to_string());
        assert_eq!(expand_with(&s(&["26.*", "1.21.11"]), &rel, &latest).unwrap(), s(&["26.4.1", "26.4", "26.3", "26.2", "26.1.2", "26.1", "1.21.11"]));
        assert_eq!(expand_with(&s(&[">=26.3"]), &rel, &latest).unwrap(), s(&["26.4.1", "26.4", "26.3"]));
        assert_eq!(expand_with(&s(&["latest", "26.2"]), &rel, &latest).unwrap(), s(&["26.4.1", "26.2"]));
        assert!(matches!(expand_with(&s(&["27.*"]), &rel, &latest), Err(Fail::Heresy(m)) if m == "targets: '27.*' matches no Minecraft release"));
        // "26." keeps the dot: 260 isn't 26.x
        assert_eq!(expand_with(&s(&["2.*"]), &|| Ok(vec!["26.1".into(), "2.0".into()]), &latest).unwrap(), s(&["2.0"]));
    }
}
