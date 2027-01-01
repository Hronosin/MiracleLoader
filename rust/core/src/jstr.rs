//! Java's ways with strings, where the output depends on them: `String.hashCode` (Yukari's and
//! the appraisals' picks, the placeholder textures' colours), `Double.toString`, and what
//! `Character.isWhitespace` calls blank (so `strip()` and `isBlank()` agree with the Java tool).

/// `String.hashCode()`: over UTF-16 code units, wrapping.
pub fn hash_code(s: &str) -> i32 {
    let mut h: i32 = 0;
    for u in s.encode_utf16() {
        h = h.wrapping_mul(31).wrapping_add(u as i32);
    }
    h
}

/// `Math.floorMod(a, b)` for a positive `b`.
pub fn floor_mod(a: i64, b: i64) -> i64 {
    ((a % b) + b) % b
}

/// `Character.isWhitespace`: space separators but the no-break ones, and the ASCII controls
/// \t \n \u000B \f \r \u001C-\u001F.
pub fn is_whitespace(c: char) -> bool {
    match c {
        '\t' | '\n' | '\u{000B}' | '\u{000C}' | '\r' | '\u{001C}'..='\u{001F}' => true,
        '\u{00A0}' | '\u{2007}' | '\u{202F}' => false,
        ' ' | '\u{1680}' | '\u{2000}'..='\u{2006}' | '\u{2008}'..='\u{200A}' | '\u{2028}' | '\u{2029}' | '\u{205F}'
        | '\u{3000}' => true,
        _ => false,
    }
}

/// `String.strip()`.
pub fn strip(s: &str) -> &str {
    s.trim_matches(is_whitespace)
}

/// `String.stripTrailing()`.
pub fn strip_trailing(s: &str) -> &str {
    s.trim_end_matches(is_whitespace)
}

/// `String.isBlank()`.
pub fn is_blank(s: &str) -> bool {
    s.chars().all(is_whitespace)
}

/// Length in UTF-16 units, as Java's `length()`.
pub fn jlen(s: &str) -> usize {
    s.encode_utf16().count()
}

/// `s.substring(0, n)` in UTF-16 units (a split surrogate pair loses its half).
pub fn jprefix(s: &str, n: usize) -> String {
    let units: Vec<u16> = s.encode_utf16().take(n).collect();
    String::from_utf16_lossy(&units)
}

/// `Double.toString(d)` (Java 19 and later: the shortest digits that read back the same).
pub fn double_to_string(d: f64) -> String {
    if d.is_nan() {
        return "NaN".into();
    }
    if d.is_infinite() {
        return if d > 0.0 { "Infinity".into() } else { "-Infinity".into() };
    }
    if d == 0.0 {
        return if d.is_sign_negative() { "-0.0".into() } else { "0.0".into() };
    }
    let sci = format!("{:e}", d.abs()); // "1.2345e6": the shortest digits
    let (mant, exp) = sci.split_once('e').unwrap();
    let exp: i32 = exp.parse().unwrap();
    let digits: String = mant.chars().filter(|c| *c != '.').collect();
    let sign = if d < 0.0 { "-" } else { "" };
    let a = d.abs();
    if (1e-3..1e7).contains(&a) {
        if exp >= 0 {
            let e = exp as usize;
            let (int, frac) = if digits.len() > e + 1 {
                (digits[..=e].to_string(), digits[e + 1..].to_string())
            } else {
                (format!("{}{}", digits, "0".repeat(e + 1 - digits.len())), String::new())
            };
            format!("{sign}{int}.{}", if frac.is_empty() { "0".to_string() } else { frac })
        } else {
            format!("{sign}0.{}{}", "0".repeat((-exp - 1) as usize), digits)
        }
    } else {
        let (first, rest) = digits.split_at(1);
        format!("{sign}{first}.{}E{exp}", if rest.is_empty() { "0" } else { rest })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hash_codes_are_javas() {
        assert_eq!(hash_code(""), 0);
        assert_eq!(hash_code("hello"), 99162322);
        assert_eq!(hash_code("smite"), 109556736);
        // a character outside the BMP counts as its two surrogates
        assert_eq!(hash_code("🐉"), 0xD83D * 31 + 0xDC09);
        assert_eq!(floor_mod(-7, 3), 2);
    }

    #[test]
    fn doubles_print_as_java() {
        for (d, s) in [
            (1.5, "1.5"),
            (2000.0, "2000.0"),
            (1.0, "1.0"),
            (0.001, "0.001"),
            (0.0001, "1.0E-4"),
            (1e7, "1.0E7"),
            (9999999.0, "9999999.0"),
            (123456789.0, "1.23456789E8"),
            (-0.5, "-0.5"),
            (0.1 + 0.2, "0.30000000000000004"),
            (f64::INFINITY, "Infinity"),
            (f64::NAN, "NaN"),
            (-0.0, "-0.0"),
            (1e300, "1.0E300"),
        ] {
            assert_eq!(double_to_string(d), s, "{d}");
        }
    }

    #[test]
    fn whitespace_is_javas() {
        assert_eq!(strip("\u{00A0}x \t"), "\u{00A0}x");
        assert!(is_blank(" \t\n"));
        assert!(!is_blank("\u{00A0}"));
    }
}
