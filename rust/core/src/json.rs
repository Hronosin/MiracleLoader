//! Just enough JSON, as the Java tool's `Json` has it: objects keep their order, numbers are
//! longs or doubles, and `write` pretty-prints with four spaces, byte for byte the same.

use indexmap::IndexMap;

use crate::jstr;

#[derive(Debug, Clone, PartialEq)]
pub enum Json {
    Null,
    Bool(bool),
    Long(i64),
    Double(f64),
    Str(String),
    Arr(Vec<Json>),
    Obj(IndexMap<String, Json>),
}

#[derive(Debug, Clone)]
pub struct JsonError(pub String);

impl std::fmt::Display for JsonError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(&self.0)
    }
}

impl std::error::Error for JsonError {}

impl Json {
    /// `get(root, "downloads", "client", "url")`; None if any step is missing (or null).
    pub fn get(&self, path: &[&str]) -> Option<&Json> {
        let mut cur = self;
        for p in path {
            match cur {
                Json::Obj(m) => cur = m.get(*p)?,
                _ => return None,
            }
        }
        if matches!(cur, Json::Null) {
            None
        } else {
            Some(cur)
        }
    }

    /// Like Java's `Json.str`: the value's `toString()`, or None.
    pub fn str(&self, path: &[&str]) -> Option<String> {
        self.get(path).map(|v| v.java_string())
    }

    /// The elements of an array (none for anything else).
    pub fn arr(&self) -> &[Json] {
        match self {
            Json::Arr(a) => a,
            _ => &[],
        }
    }

    pub fn arr_at(&self, path: &[&str]) -> &[Json] {
        self.get(path).map(|v| v.arr()).unwrap_or(&[])
    }

    pub fn obj(&self) -> Option<&IndexMap<String, Json>> {
        match self {
            Json::Obj(m) => Some(m),
            _ => None,
        }
    }

    pub fn as_str(&self) -> Option<&str> {
        match self {
            Json::Str(s) => Some(s),
            _ => None,
        }
    }

    /// Java's `String.valueOf` of what the parser made.
    pub fn java_string(&self) -> String {
        match self {
            Json::Null => "null".into(),
            Json::Bool(b) => b.to_string(),
            Json::Long(n) => n.to_string(),
            Json::Double(d) => jstr::double_to_string(*d),
            Json::Str(s) => s.clone(),
            Json::Arr(a) => format!("[{}]", a.iter().map(|v| v.java_string()).collect::<Vec<_>>().join(", ")),
            Json::Obj(m) => format!("{{{}}}", m.iter().map(|(k, v)| format!("{k}={}", v.java_string())).collect::<Vec<_>>().join(", ")),
        }
    }

    pub fn str_(s: impl Into<String>) -> Json {
        Json::Str(s.into())
    }

    /// An object from pairs, in order.
    pub fn object<const N: usize>(pairs: [(&str, Json); N]) -> Json {
        Json::Obj(pairs.into_iter().map(|(k, v)| (k.to_string(), v)).collect())
    }
}

pub fn parse(text: &str) -> Result<Json, JsonError> {
    let mut p = Parser { s: text.chars().collect(), i: 0 };
    p.ws();
    let v = p.value()?;
    p.ws();
    if p.i != p.s.len() {
        return Err(p.error("trailing text"));
    }
    Ok(v)
}

struct Parser {
    s: Vec<char>,
    i: usize,
}

impl Parser {
    fn error(&self, msg: &str) -> JsonError {
        JsonError(format!("JSON: {msg} at {}", self.i))
    }

    fn at(&self) -> Result<char, JsonError> {
        self.s.get(self.i).copied().ok_or_else(|| JsonError(format!("Index {} out of bounds for length {}", self.i, self.s.len())))
    }

    fn next(&mut self) -> Result<char, JsonError> {
        let c = self.at()?;
        self.i += 1;
        Ok(c)
    }

    fn ws(&mut self) {
        while self.i < self.s.len() && jstr::is_whitespace(self.s[self.i]) {
            self.i += 1;
        }
    }

    fn value(&mut self) -> Result<Json, JsonError> {
        match self.at()? {
            '{' => self.object(),
            '[' => self.array(),
            '"' => self.string().map(Json::Str),
            't' => self.literal("true", Json::Bool(true)),
            'f' => self.literal("false", Json::Bool(false)),
            'n' => self.literal("null", Json::Null),
            _ => self.number(),
        }
    }

    fn literal(&mut self, word: &str, v: Json) -> Result<Json, JsonError> {
        let w: Vec<char> = word.chars().collect();
        if self.s.len() < self.i + w.len() || self.s[self.i..self.i + w.len()] != w[..] {
            return Err(self.error(&format!("expected {word}")));
        }
        self.i += w.len();
        Ok(v)
    }

    fn object(&mut self) -> Result<Json, JsonError> {
        let mut m = IndexMap::new();
        self.i += 1;
        self.ws();
        if self.at()? == '}' {
            self.i += 1;
            return Ok(Json::Obj(m));
        }
        loop {
            self.ws();
            let k = self.string()?;
            self.ws();
            if self.next()? != ':' {
                return Err(self.error("expected :"));
            }
            self.ws();
            let v = self.value()?;
            m.insert(k, v);
            self.ws();
            match self.next()? {
                '}' => return Ok(Json::Obj(m)),
                ',' => {}
                _ => return Err(self.error("expected , or }")),
            }
        }
    }

    fn array(&mut self) -> Result<Json, JsonError> {
        let mut a = Vec::new();
        self.i += 1;
        self.ws();
        if self.at()? == ']' {
            self.i += 1;
            return Ok(Json::Arr(a));
        }
        loop {
            self.ws();
            a.push(self.value()?);
            self.ws();
            match self.next()? {
                ']' => return Ok(Json::Arr(a)),
                ',' => {}
                _ => return Err(self.error("expected , or ]")),
            }
        }
    }

    fn string(&mut self) -> Result<String, JsonError> {
        if self.at()? != '"' {
            return Err(self.error("expected string"));
        }
        self.i += 1;
        let mut units: Vec<u16> = Vec::new();
        let mut buf = [0u16; 2];
        loop {
            let c = self.next()?;
            if c == '"' {
                return Ok(String::from_utf16_lossy(&units));
            }
            if c != '\\' {
                units.extend_from_slice(c.encode_utf16(&mut buf));
                continue;
            }
            let e = self.next()?;
            match e {
                '"' | '\\' | '/' => units.push(e as u16),
                'b' => units.push(8),
                'f' => units.push(12),
                'n' => units.push(10),
                'r' => units.push(13),
                't' => units.push(9),
                'u' => {
                    let hex: String = self.s.get(self.i..self.i + 4).map(|h| h.iter().collect()).unwrap_or_default();
                    let v = u16::from_str_radix(&hex, 16).map_err(|_| JsonError(format!("For input string: \"{hex}\"")))?;
                    units.push(v);
                    self.i += 4;
                }
                _ => return Err(self.error("bad escape")),
            }
        }
    }

    fn number(&mut self) -> Result<Json, JsonError> {
        let start = self.i;
        while self.i < self.s.len() && "+-0123456789.eE".contains(self.s[self.i]) {
            self.i += 1;
        }
        let n: String = self.s[start..self.i].iter().collect();
        if n.is_empty() {
            return Err(self.error(&format!("unexpected character '{}'", self.at()?)));
        }
        if n.contains(['.', 'e', 'E']) {
            return n.parse::<f64>().map(Json::Double).map_err(|_| JsonError(format!("For input string: \"{n}\"")));
        }
        n.parse::<i64>().map(Json::Long).map_err(|_| JsonError(format!("For input string: \"{n}\"")))
    }
}

/// Pretty JSON, indented by four spaces, a line end after: the Java tool's `Json.write`.
pub fn write(v: &Json) -> String {
    let mut sb = String::new();
    write_at(&mut sb, v, "");
    sb.push('\n');
    sb
}

fn write_at(sb: &mut String, v: &Json, at: &str) {
    let inner = format!("{at}    ");
    match v {
        Json::Null => sb.push_str("null"),
        Json::Obj(m) if m.is_empty() => sb.push_str("{}"),
        Json::Obj(m) => {
            sb.push('{');
            for (n, (k, e)) in m.iter().enumerate() {
                sb.push_str(if n == 0 { "\n" } else { ",\n" });
                sb.push_str(&inner);
                quote(sb, k);
                sb.push_str(": ");
                write_at(sb, e, &inner);
            }
            sb.push('\n');
            sb.push_str(at);
            sb.push('}');
        }
        Json::Arr(l) if l.is_empty() => sb.push_str("[]"),
        Json::Arr(l) => {
            sb.push('[');
            for (n, e) in l.iter().enumerate() {
                sb.push_str(if n == 0 { "\n" } else { ",\n" });
                sb.push_str(&inner);
                write_at(sb, e, &inner);
            }
            sb.push('\n');
            sb.push_str(at);
            sb.push(']');
        }
        Json::Bool(b) => sb.push_str(&b.to_string()),
        Json::Long(n) => sb.push_str(&n.to_string()),
        Json::Double(d) => sb.push_str(&jstr::double_to_string(*d)),
        Json::Str(s) => quote(sb, s),
    }
}

/// A JSON string as the Java tools write it: \" \\ \n \r \t, other controls as \u00XX.
pub fn quote(sb: &mut String, s: &str) {
    sb.push('"');
    for c in s.chars() {
        match c {
            '"' => sb.push_str("\\\""),
            '\\' => sb.push_str("\\\\"),
            '\n' => sb.push_str("\\n"),
            '\r' => sb.push_str("\\r"),
            '\t' => sb.push_str("\\t"),
            c if (c as u32) < 0x20 => sb.push_str(&format!("\\u{:04x}", c as u32)),
            c => sb.push(c),
        }
    }
    sb.push('"');
}

pub fn quoted(s: &str) -> String {
    let mut sb = String::new();
    quote(&mut sb, s);
    sb
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn round_trip_keeps_order_and_numbers() {
        let j = parse(r#"{"b": 1, "a": [1.5, "x\u00e9", true, null], "c": {}}"#).unwrap();
        assert_eq!(j.java_string(), "{b=1, a=[1.5, xé, true, null], c={}}");
        assert_eq!(
            write(&j),
            "{\n    \"b\": 1,\n    \"a\": [\n        1.5,\n        \"xé\",\n        true,\n        null\n    ],\n    \"c\": {}\n}\n"
        );
        assert_eq!(j.str(&["b"]).as_deref(), Some("1"));
        assert!(j.get(&["a", "x"]).is_none());
    }

    #[test]
    fn surrogate_pairs_come_together() {
        assert_eq!(parse(r#""\ud83d\udc09""#).unwrap().java_string(), "🐉");
    }

    #[test]
    fn errors_say_where() {
        assert_eq!(parse("{\"a\" 1}").unwrap_err().0, "JSON: expected : at 6");
        assert_eq!(parse("[1] x").unwrap_err().0, "JSON: trailing text at 4");
    }
}
