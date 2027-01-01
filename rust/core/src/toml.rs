//! MiniToml, the loader's TOML subset (loader/src/.../MiniToml.java), to the letter: what it
//! accepts, what it makes of it, and the words it refuses with. `miracle.mod.toml`,
//! `miracle.project.toml` and `bake.toml` are read by both, so the two must never disagree; the
//! tests compare them case by case against the Java parser (test-fixtures/TomlParity.java).

use indexmap::IndexMap;

use crate::jstr;

/// A value: a string, a list of strings, a table of strings (in its order), true/false, or a number.
#[derive(Debug, Clone, PartialEq)]
pub enum Value {
    Str(String),
    List(Vec<String>),
    Table(IndexMap<String, String>),
    Bool(bool),
    Long(i64),
    Double(f64),
}

impl Value {
    pub fn as_str(&self) -> Option<&str> {
        match self {
            Value::Str(s) => Some(s),
            _ => None,
        }
    }

    pub fn as_list(&self) -> Option<&[String]> {
        match self {
            Value::List(l) => Some(l),
            _ => None,
        }
    }

    /// What Java's `toString()` makes of it: `[a, b]`, `{k=v}`, `1.5`, `true`.
    pub fn java_string(&self) -> String {
        match self {
            Value::Str(s) => s.clone(),
            Value::List(l) => format!("[{}]", l.join(", ")),
            Value::Table(t) => {
                format!("{{{}}}", t.iter().map(|(k, v)| format!("{k}={v}")).collect::<Vec<_>>().join(", "))
            }
            Value::Bool(b) => b.to_string(),
            Value::Long(n) => n.to_string(),
            Value::Double(d) => jstr::double_to_string(*d),
        }
    }
}

pub type Doc = IndexMap<String, Value>;

/// The whole document as Java prints its map: `{id=a, n=42}`.
pub fn java_string(doc: &Doc) -> String {
    format!("{{{}}}", doc.iter().map(|(k, v)| format!("{k}={}", v.java_string())).collect::<Vec<_>>().join(", "))
}

/// A refusal: "line N: what's wrong".
#[derive(Debug, Clone, PartialEq)]
pub struct ParseError(pub String);

impl std::fmt::Display for ParseError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(&self.0)
    }
}

fn err(line: usize, msg: impl Into<String>) -> ParseError {
    ParseError(format!("line {line}: {}", msg.into()))
}

pub fn parse(text: &str) -> Result<Doc, ParseError> {
    let text = text.strip_prefix('\u{FEFF}').unwrap_or(text);
    let mut out: Doc = IndexMap::new();
    let mut c = Cursor { s: text.chars().collect(), pos: 0, line: 1 };
    let mut section: Option<String> = None;
    let mut dotted: std::collections::HashSet<String> = Default::default();
    loop {
        c.skip_blank();
        if c.at_end() {
            return Ok(out);
        }
        let line_no = c.line;
        if c.peek() == '[' {
            c.pos += 1;
            if c.peek() == '[' {
                return Err(err(line_no, "arrays of tables ([[...]]) are not supported, keep it simpler"));
            }
            c.skip_spaces();
            let name = c.read_key()?;
            c.skip_spaces();
            if c.peek() != ']' {
                return Err(err(line_no, if name.is_empty() { "bad table name" } else { "a table is one [name], not nested" }));
            }
            c.pos += 1;
            c.end_of_line()?;
            if out.contains_key(&name) {
                return Err(err(line_no, format!("duplicate key '{name}'")));
            }
            out.insert(name.clone(), Value::Table(IndexMap::new()));
            section = Some(name);
            continue;
        }
        let key_start = c.pos;
        let key = c.read_key()?;
        c.skip_spaces();
        let mut sub: Option<String> = None;
        if c.peek() == '.' {
            c.pos += 1;
            c.skip_spaces();
            let s = c.read_key()?;
            c.skip_spaces();
            if s.is_empty() || c.peek() == '.' {
                return Err(err(line_no, format!("bad key '{key}.': one dot, table.key, and no deeper")));
            }
            sub = Some(s);
        }
        if c.peek() != '=' || key.is_empty() && !c.starts_with_at("\"\"", key_start) && !c.starts_with_at("''", key_start) {
            c.pos = key_start;
            let rest = c.rest_of_line();
            return Err(match rest.find('=') {
                None => err(line_no, "expected key = value"),
                Some(i) => err(line_no, format!("bad key '{}'", jstr::strip(&rest[..i]))),
            });
        }
        c.pos += 1;
        c.skip_spaces();
        if section.is_some() || sub.is_some() {
            let (table_key, k) = match (&section, &sub) {
                (Some(sec), None) => (sec.clone(), key.clone()),
                (sec, Some(s)) => {
                    if sec.is_some() {
                        return Err(err(line_no, format!("a table is one level: '{key}.{s}' inside a [table]")));
                    }
                    match out.get(&key) {
                        None => {
                            out.insert(key.clone(), Value::Table(IndexMap::new()));
                        }
                        Some(Value::Table(_)) if dotted.contains(&key) => {}
                        Some(_) => return Err(err(line_no, format!("duplicate key '{key}'"))),
                    }
                    dotted.insert(key.clone());
                    (key.clone(), s.clone())
                }
                (None, None) => unreachable!(),
            };
            if !c.starts_string() {
                return Err(err(line_no, format!("tables may only contain strings ('{k}')")));
            }
            let v = c.read_string()?;
            let Some(Value::Table(table)) = out.get_mut(&table_key) else { unreachable!() };
            if table.insert(k.clone(), v).is_some() {
                return Err(err(line_no, format!("duplicate key '{k}'")));
            }
        } else {
            if out.contains_key(&key) {
                return Err(err(line_no, format!("duplicate key '{key}'")));
            }
            let value = if c.starts_string() {
                Value::Str(c.read_string()?)
            } else if c.peek() == '[' {
                Value::List(c.read_array()?)
            } else if c.peek() == '{' {
                Value::Table(c.read_table()?)
            } else {
                c.read_bare()?
            };
            out.insert(key, value);
        }
        c.end_of_line()?;
    }
}

struct Cursor {
    s: Vec<char>,
    pos: usize,
    line: usize,
}

impl Cursor {
    fn at_end(&self) -> bool {
        self.pos >= self.s.len()
    }

    fn peek(&self) -> char {
        self.peek_at(0)
    }

    fn peek_at(&self, ahead: usize) -> char {
        self.s.get(self.pos + ahead).copied().unwrap_or('\0')
    }

    fn starts_with_at(&self, what: &str, at: usize) -> bool {
        what.chars().enumerate().all(|(i, ch)| self.s.get(at + i) == Some(&ch))
    }

    fn at_line_end(&self) -> bool {
        self.at_end() || matches!(self.peek(), '\n' | '\r' | '#')
    }

    fn rest_of_line(&self) -> String {
        let mut end = self.pos;
        while end < self.s.len() && self.s[end] != '\n' {
            end += 1;
        }
        self.s[self.pos..end].iter().collect()
    }

    fn skip_spaces(&mut self) {
        while !self.at_end() && matches!(self.peek(), ' ' | '\t') {
            self.pos += 1;
        }
    }

    fn skip_blank(&mut self) {
        while !self.at_end() {
            match self.peek() {
                ' ' | '\t' | '\r' => self.pos += 1,
                '\n' => {
                    self.pos += 1;
                    self.line += 1;
                }
                '#' => {
                    while !self.at_end() && self.peek() != '\n' {
                        self.pos += 1;
                    }
                }
                _ => return,
            }
        }
    }

    fn end_of_line(&mut self) -> Result<(), ParseError> {
        self.skip_spaces();
        if self.peek() == '#' {
            while !self.at_end() && self.peek() != '\n' {
                self.pos += 1;
            }
        }
        if self.peek() == '\r' {
            self.pos += 1;
        }
        if !self.at_end() && self.peek() != '\n' {
            return Err(err(self.line, "unexpected text after value"));
        }
        Ok(())
    }

    fn read_key(&mut self) -> Result<String, ParseError> {
        if self.starts_string() {
            return self.read_string();
        }
        let start = self.pos;
        while !self.at_end() && bare(self.peek()) {
            self.pos += 1;
        }
        Ok(self.s[start..self.pos].iter().collect())
    }

    fn starts_string(&self) -> bool {
        matches!(self.peek(), '"' | '\'')
    }

    fn read_string(&mut self) -> Result<String, ParseError> {
        let q = self.peek();
        let start_line = self.line;
        let multi = self.peek_at(1) == q && self.peek_at(2) == q;
        self.pos += if multi { 3 } else { 1 };
        if multi {
            if self.peek() == '\r' && self.peek_at(1) == '\n' {
                self.pos += 2;
                self.line += 1;
            } else if self.peek() == '\n' {
                self.pos += 1;
                self.line += 1;
            }
        }
        let mut sb = String::new();
        while !self.at_end() {
            let ch = self.s[self.pos];
            if ch == q && (!multi || self.peek_at(1) == q && self.peek_at(2) == q) {
                if multi {
                    while self.peek_at(3) == q {
                        sb.push(q);
                        self.pos += 1;
                    }
                    self.pos += 3;
                } else {
                    self.pos += 1;
                }
                return Ok(sb);
            }
            if ch == '\n' {
                if !multi {
                    break;
                }
                self.line += 1;
            }
            self.pos += 1;
            if ch == '\\' && q == '"' {
                if self.at_end() {
                    break;
                }
                let esc = self.s[self.pos];
                self.pos += 1;
                match esc {
                    '"' => sb.push('"'),
                    '\\' => sb.push('\\'),
                    'n' => sb.push('\n'),
                    't' => sb.push('\t'),
                    'r' => sb.push('\r'),
                    'b' => sb.push('\u{0008}'),
                    'f' => sb.push('\u{000C}'),
                    'e' => sb.push('\u{001B}'),
                    'u' | 'U' => {
                        let n = if esc == 'u' { 4 } else { 8 };
                        let hex: String =
                            if self.pos + n <= self.s.len() { self.s[self.pos..self.pos + n].iter().collect() } else { String::new() };
                        if hex.chars().count() != n || !hex.chars().all(|c| c.is_ascii_hexdigit()) {
                            return Err(err(self.line, format!("\\{esc} needs {n} hex digits")));
                        }
                        // Integer.parseInt of 8 hex digits: above 7FFFFFFF it doesn't fit, and Java throws
                        // NumberFormatException there, not a ParseException (MiniToml's own crack)
                        let cp = match i32::from_str_radix(&hex, 16) {
                            Ok(v) => v,
                            Err(_) => return Err(ParseError(format!("!crash NumberFormatException: For input string: \"{hex}\" under radix 16"))),
                        };
                        match char::from_u32(cp as u32) {
                            Some(chr) if cp >= 0 => sb.push(chr),
                            _ => return Err(err(self.line, format!("\\{esc}{hex} is not a Unicode character"))),
                        }
                        self.pos += n;
                    }
                    '\n' | '\r' | ' ' | '\t' => {
                        if !multi {
                            let what = if esc == '\n' || esc == '\r' { "(line end)".to_string() } else { esc.to_string() };
                            return Err(err(self.line, format!("unknown escape \\{what}")));
                        }
                        self.pos -= 1;
                        while !self.at_end() && matches!(self.peek(), ' ' | '\t' | '\r' | '\n') {
                            if self.peek() == '\n' {
                                self.line += 1;
                            }
                            self.pos += 1;
                        }
                    }
                    other => return Err(err(self.line, format!("unknown escape \\{other}"))),
                }
            } else if ch == '\r' && multi && self.peek() == '\n' {
                // \r\n inside: a line end, as \n
            } else {
                sb.push(ch);
            }
        }
        Err(err(start_line, "unterminated string"))
    }

    fn read_bare(&mut self) -> Result<Value, ParseError> {
        let start = self.pos;
        while !self.at_end() && !matches!(self.peek(), ' ' | '\t' | '#' | '\n' | '\r') {
            self.pos += 1;
        }
        let word: String = self.s[start..self.pos].iter().collect();
        match word.as_str() {
            "true" => return Ok(Value::Bool(true)),
            "false" => return Ok(Value::Bool(false)),
            "inf" | "+inf" => return Ok(Value::Double(f64::INFINITY)),
            "-inf" => return Ok(Value::Double(f64::NEG_INFINITY)),
            "nan" | "+nan" | "-nan" => return Ok(Value::Double(f64::NAN)),
            _ => {}
        }
        let n = word.replace('_', "");
        let out_of_range = || err(self.line, format!("number out of range: {word}"));
        if is_integer(&n) {
            return n.parse::<i64>().map(Value::Long).map_err(|_| out_of_range());
        }
        for (prefix, radix, ok) in [("0x", 16, "0123456789abcdefABCDEF"), ("0o", 8, "01234567"), ("0b", 2, "01")] {
            if let Some(rest) = n.strip_prefix(prefix) {
                if !rest.is_empty() && rest.chars().all(|c| ok.contains(c)) {
                    return u64::from_str_radix(rest, radix).map(|v| Value::Long(v as i64)).map_err(|_| out_of_range());
                }
            }
        }
        if is_float(&n) {
            return Ok(Value::Double(n.parse::<f64>().unwrap_or(f64::NAN)));
        }
        Err(err(
            self.line,
            if word.is_empty() {
                "missing value".to_string()
            } else {
                format!("expected \"string\", [array], true/false or a number, not {word}")
            },
        ))
    }

    fn read_table(&mut self) -> Result<IndexMap<String, String>, ParseError> {
        self.pos += 1;
        let mut table = IndexMap::new();
        self.skip_spaces();
        if self.peek() == '}' {
            self.pos += 1;
            return Ok(table);
        }
        loop {
            self.skip_spaces();
            let key = self.read_key()?;
            if key.is_empty() && !self.starts_string() {
                return Err(err(
                    self.line,
                    if self.at_line_end() && self.peek() != '#' {
                        "unterminated inline table: tables stay on one line".to_string()
                    } else {
                        format!("bad key in inline table at '{}'", self.rest_of_line())
                    },
                ));
            }
            self.skip_spaces();
            if self.peek() != '=' {
                return Err(err(self.line, format!("expected = after '{key}' in inline table")));
            }
            self.pos += 1;
            self.skip_spaces();
            if !self.starts_string() {
                return Err(err(self.line, format!("inline tables may only contain strings ('{key}')")));
            }
            let value = self.read_string()?;
            if table.insert(key.clone(), value).is_some() {
                return Err(err(self.line, format!("duplicate key '{key}' in inline table")));
            }
            self.skip_spaces();
            let ch = self.peek();
            if ch == '}' {
                self.pos += 1;
                return Ok(table);
            }
            if ch != ',' {
                return Err(err(
                    self.line,
                    if self.at_line_end() { "unterminated inline table: tables stay on one line" } else { "expected , or } in inline table" },
                ));
            }
            self.pos += 1;
        }
    }

    fn read_array(&mut self) -> Result<Vec<String>, ParseError> {
        let start_line = self.line;
        self.pos += 1;
        let mut items = Vec::new();
        loop {
            self.skip_blank();
            if self.at_end() {
                return Err(err(start_line, "unterminated array"));
            }
            if self.peek() == ']' {
                self.pos += 1;
                return Ok(items);
            }
            if !self.starts_string() {
                return Err(err(self.line, "arrays may only contain strings"));
            }
            items.push(self.read_string()?);
            self.skip_blank();
            let ch = self.peek();
            if ch == ']' {
                self.pos += 1;
                return Ok(items);
            }
            if ch != ',' {
                return Err(err(self.line, if self.at_end() { "unterminated array" } else { "expected , or ] in array" }));
            }
            self.pos += 1;
        }
    }
}

fn bare(ch: char) -> bool {
    ch.is_ascii_alphanumeric() || ch == '_' || ch == '-'
}

/// `[+-]?\d+`
fn is_integer(n: &str) -> bool {
    let d = n.strip_prefix(['+', '-']).unwrap_or(n);
    !d.is_empty() && d.chars().all(|c| c.is_ascii_digit())
}

/// `[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?`
fn is_float(n: &str) -> bool {
    let b = n.strip_prefix(['+', '-']).unwrap_or(n).as_bytes();
    let mut i = 0;
    let digits = |i: &mut usize| {
        let s = *i;
        while *i < b.len() && b[*i].is_ascii_digit() {
            *i += 1;
        }
        *i - s
    };
    if digits(&mut i) > 0 {
        if i < b.len() && b[i] == b'.' {
            i += 1;
            digits(&mut i);
        }
    } else if i < b.len() && b[i] == b'.' {
        i += 1;
        if digits(&mut i) == 0 {
            return false;
        }
    } else {
        return false;
    }
    if i < b.len() && (b[i] == b'e' || b[i] == b'E') {
        i += 1;
        if i < b.len() && (b[i] == b'+' || b[i] == b'-') {
            i += 1;
        }
        if digits(&mut i) == 0 {
            return false;
        }
    }
    i == b.len()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn is(toml: &str, want: &str) {
        let got = match parse(toml) {
            Ok(d) => java_string(&d),
            Err(e) => format!("refused: {e}"),
        };
        assert_eq!(got, want, "for {toml:?}");
    }

    /// test-fixtures/MiniTomlCheck.java's cases, verbatim.
    #[test]
    fn mini_toml_check() {
        is("id = \"a\"\nn = 42\nf = 1.5\nb = true # yes\n", "{id=a, n=42, f=1.5, b=true}");
        is("\u{FEFF}id = \"a\"\n", "{id=a}");
        is("id = \"a\"\r\nauthors = [\"x\"]\r\n", "{id=a, authors=[x]}");
        is("authors = [\n  \"Ann\",  # the first\n  \"Bo\",\n]\nid = \"x\"\n", "{authors=[Ann, Bo], id=x}");
        is("authors = [\n  \"Ann\",\n", "refused: line 1: unterminated array");
        is("a = [1, 2]", "refused: line 1: arrays may only contain strings");
        is("path = 'C:\\mods\\x'\n", "{path=C:\\mods\\x}");
        is("d = \"\"\"\nOne\nTwo \\\n   three\"\"\"\n", "{d=One\nTwo three}");
        is("d = '''\nraw \\n here'''\n", "{d=raw \\n here}");
        is("d = \"\"\"\nnever closed\n", "refused: line 1: unterminated string");
        is("s = \"\\u00e9\\U0001F409\"\n", "{s=é🐉}");
        is("s = \"\\uD800\"\n", "refused: line 1: \\uD800 is not a Unicode character");
        is("s = \"\\q\"\n", "refused: line 1: unknown escape \\q");
        is(
            "id = \"a\"\n[links]\nhomepage = \"https://h\"\n\"issue tracker\" = \"https://i\"\n",
            "{id=a, links={homepage=https://h, issue tracker=https://i}}",
        );
        is("[links]\nx = 1\n", "refused: line 2: tables may only contain strings ('x')");
        is("links = { a = \"b\" }\n[links]\n", "refused: line 2: duplicate key 'links'");
        is("[a.b]\n", "refused: line 1: a table is one [name], not nested");
        is("[[a]]\n", "refused: line 1: arrays of tables ([[...]]) are not supported, keep it simpler");
        is("links.homepage = \"h\"\nlinks.wiki = \"w\"\n", "{links={homepage=h, wiki=w}}");
        is("links = { a = \"b\" }\nlinks.c = \"d\"\n", "refused: line 2: duplicate key 'links'");
        is("a.b.c = \"d\"\n", "refused: line 1: bad key 'a.': one dot, table.key, and no deeper");
        is("my key = 1\n", "refused: line 1: bad key 'my key'");
        is("just words\n", "refused: line 1: expected key = value");
        is("a = 1\na = 2\n", "refused: line 2: duplicate key 'a'");
        is("a = 1 2\n", "refused: line 1: unexpected text after value");
        is("links = { homepage = \"x\"\n", "refused: line 1: unterminated inline table: tables stay on one line");
        is("icon = { 16 = \"a.png\", \"odd key\" = 'b' }\n", "{icon={16=a.png, odd key=b}}");
        is("h = 0xFF\no = 0o17\nb = 0b101\nu = 1_000\ne = 2e3\n", "{h=255, o=15, b=5, u=1000, e=2000.0}");
        is("a =\n", "refused: line 1: missing value");
        is("a = [\n\"x\",\n\"y\"\n]\nb = nope\n", "refused: line 5: expected \"string\", [array], true/false or a number, not nope");
    }

    #[test]
    fn numbers() {
        is("a = 9223372036854775808\n", "refused: line 1: number out of range: 9223372036854775808");
        is("a = 0xFFFFFFFFFFFFFFFF\n", "{a=-1}");
        is("a = .5\nb = 1.\nc = +3\n", "{a=0.5, b=1.0, c=3}");
        is("a = 1e\n", "refused: line 1: expected \"string\", [array], true/false or a number, not 1e");
    }
}
