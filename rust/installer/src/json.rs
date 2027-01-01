//! JSON written the way the Java toolchain's `Json.write` writes it (four spaces, `": "`, a final
//! newline, keys in their order), so an instance set up by the installer is byte for byte the one
//! `miracle consecrate` sets up.

use serde_json::Value;

pub fn parse(text: &str) -> Result<Value, serde_json::Error> {
    serde_json::from_str(text.trim_start_matches('\u{feff}'))
}

pub fn write(v: &Value) -> String {
    let mut s = String::new();
    write_at(&mut s, v, "");
    s.push('\n');
    s
}

fn write_at(s: &mut String, v: &Value, at: &str) {
    let inner = format!("{at}    ");
    match v {
        Value::Null => s.push_str("null"),
        Value::Bool(b) => s.push_str(if *b { "true" } else { "false" }),
        Value::Number(n) => {
            if n.is_f64() {
                s.push_str(&java_double(n.as_f64().unwrap_or(0.0)));
            } else {
                s.push_str(&n.to_string());
            }
        }
        Value::String(t) => quote(s, t),
        Value::Array(a) if a.is_empty() => s.push_str("[]"),
        Value::Array(a) => {
            s.push('[');
            for (i, e) in a.iter().enumerate() {
                s.push_str(if i == 0 { "\n" } else { ",\n" });
                s.push_str(&inner);
                write_at(s, e, &inner);
            }
            s.push('\n');
            s.push_str(at);
            s.push(']');
        }
        Value::Object(m) if m.is_empty() => s.push_str("{}"),
        Value::Object(m) => {
            s.push('{');
            for (i, (k, e)) in m.iter().enumerate() {
                s.push_str(if i == 0 { "\n" } else { ",\n" });
                s.push_str(&inner);
                quote(s, k);
                s.push_str(": ");
                write_at(s, e, &inner);
            }
            s.push('\n');
            s.push_str(at);
            s.push('}');
        }
    }
}

/// Java's `Double.toString` for the doubles launcher files hold (1.0, 0.5, 1.5E7).
fn java_double(d: f64) -> String {
    if d.is_finite() && d.fract() == 0.0 && d.abs() < 1e7 {
        format!("{d:.1}")
    } else if d.is_finite() && d.abs() >= 1e7 {
        let s = format!("{d:E}"); // 1.5E7
        if s.contains('.') {
            s
        } else {
            s.replacen('E', ".0E", 1)
        }
    } else {
        format!("{d}")
    }
}

fn quote(s: &mut String, t: &str) {
    s.push('"');
    for c in t.chars() {
        match c {
            '"' => s.push_str("\\\""),
            '\\' => s.push_str("\\\\"),
            '\n' => s.push_str("\\n"),
            '\r' => s.push_str("\\r"),
            '\t' => s.push_str("\\t"),
            c if (c as u32) < 0x20 => s.push_str(&format!("\\u{:04x}", c as u32)),
            c => s.push(c),
        }
    }
    s.push('"');
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn like_java() {
        let v = json!({"a": [1, {"b": "x\"y\u{1}"}], "c": {}, "d": [], "e": 1.0, "f": true, "g": null});
        assert_eq!(
            write(&v),
            "{\n    \"a\": [\n        1,\n        {\n            \"b\": \"x\\\"y\\u0001\"\n        }\n    ],\n    \"c\": {},\n    \"d\": [],\n    \"e\": 1.0,\n    \"f\": true,\n    \"g\": null\n}\n"
        );
    }

    #[test]
    fn keeps_order_and_unicode() {
        let v = parse("{\"z\": 1, \"a\": \"Привет\"}").unwrap();
        assert_eq!(write(&v), "{\n    \"z\": 1,\n    \"a\": \"Привет\"\n}\n");
    }
}
