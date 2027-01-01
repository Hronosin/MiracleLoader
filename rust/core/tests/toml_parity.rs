//! MiniToml parity: a generated corpus (valid and broken documents, built from the subset's pieces)
//! parsed by the loader's MiniToml (through test-fixtures/MiniTomlParity.java) and by the port, line
//! for line. Skipped without build/miracle-loader.jar or a java.

use std::path::PathBuf;
use std::process::Command;

use miracle_core::toml;

/// xorshift: the same corpus every run.
struct Rng(u64);

impl Rng {
    fn next(&mut self) -> u64 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        self.0
    }

    fn pick<'a>(&mut self, xs: &[&'a str]) -> &'a str {
        xs[(self.next() % xs.len() as u64) as usize]
    }
}

const KEYS: &[&str] = &["id", "name", "version", "a", "b-c", "d_e", "\"quoted key\"", "'lit key'", "x.y", "", "1", "ü", "targets", "authors"];
const VALUES: &[&str] = &[
    "\"plain\"", "\"esc \\\" \\\\ \\t \\n \\r \\b \\f\"", "\"\\u00e9\\U0001F409\"", "\"\\U80000000\"", "\"\\uD800\"", "\"\\x\"", "\"unterminated",
    "'literal \\n'", "'unterminated", "\"\"\"\nmulti\nline\"\"\"", "\"\"\"trim \\\n   me\"\"\"", "'''\nraw\\'''", "\"\"\"open", "42", "-7", "+3", "1_000",
    "0x1F", "0o17", "0b101", "9223372036854775807", "9223372036854775808", "1.5", "-0.0", "1e3", "6.02E23", "1e400", ".5", "5.", "inf", "nan",
    "true", "false", "True", "[]", "[\"a\"]", "[\"a\", \"b\",]", "[ \"a\" , 'b' ]", "[1, 2]", "[\"a\"", "[\n  \"x\", # c\n  \"y\"\n]", "[[\"n\"]]",
    "{ a = 1 }", "1979-05-27", "", "\"a\" # comment", "\"a\" junk", "= 3", "\"\\u12\"", "'''a'''b",
];
const LINES: &[&str] = &["# a comment", "", "   ", "[section]", "[ spaced . table ]", "[[array]]", "[bad", "[]", "\t", "just words", "key", "= no key", "\u{FEFF}id = \"bom\""];
const GOOD_KEYS: &[&str] = &["id", "name", "version", "a", "b-c", "d_e", "\"quoted key\"", "targets", "authors", "n"];
const GOOD_VALUES: &[&str] = &[
    "\"plain\"", "\"esc \\\" \\\\ \\t \\n\"", "\"\\u00e9\\U0001F409\"", "'literal \\n'", "\"\"\"\nmulti\nline\"\"\"", "\"\"\"trim \\\n   me\"\"\"",
    "42", "-7", "1_000", "0x1F", "1.5", "-0.0", "1e3", "6.02E23", "1e-5", "123456789.0", "0.001", "true", "false", "[]", "[\"a\"]",
    "[\"a\", \"b\",]", "[ \"a\" , 'b' ]", "[\n  \"x\", # c\n  \"y\"\n]", "\"a\" # comment",
];
const GOOD_LINES: &[&str] = &["# a comment", "", "   ", "[section]", "[other]"];
const BREAKS: &[&str] = &["\n", "\r\n", "\n\n"];

fn corpus() -> Vec<String> {
    let mut r = Rng(0x9E3779B97F4A7C15);
    let mut out = Vec::new();
    for v in VALUES {
        out.push(format!("k = {v}\n"));
    }
    for k in KEYS {
        out.push(format!("{k} = \"v\"\n"));
    }
    for _ in 0..3000 {
        let n = 1 + r.next() % 6;
        let mut doc = String::new();
        for _ in 0..n {
            if r.next() % 4 == 0 {
                doc.push_str(r.pick(LINES));
            } else {
                let sp = r.pick(&["", " ", "  ", "\t"]);
                doc.push_str(&format!("{}{sp}={sp}{}", r.pick(KEYS), r.pick(VALUES)));
                if r.next() % 5 == 0 {
                    doc.push_str(" # trailing");
                }
            }
            doc.push_str(r.pick(BREAKS));
        }
        out.push(doc);
    }
    for _ in 0..2000 {
        let n = 1 + r.next() % 8;
        let mut doc = String::new();
        for _ in 0..n {
            if r.next() % 5 == 0 {
                doc.push_str(r.pick(GOOD_LINES));
            } else {
                doc.push_str(&format!("{} = {}", r.pick(GOOD_KEYS), r.pick(GOOD_VALUES)));
            }
            doc.push_str(r.pick(BREAKS));
        }
        out.push(doc);
    }
    out
}

fn escape(s: &str) -> String {
    s.replace('\\', "\\\\").replace('\n', "\\n").replace('\r', "\\r")
}

fn ours(text: &str) -> String {
    match toml::parse(text) {
        Ok(doc) => toml::java_string(&doc),
        Err(e) if e.0.starts_with("!crash ") => {
            let rest = &e.0[7..];
            format!("crash: {}", &rest[..rest.find(':').unwrap_or(rest.len())])
        }
        Err(e) => format!("refused: {e}"),
    }
}

#[test]
fn minitoml_parity() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    let loader = root.join("build/miracle-loader.jar");
    let java = std::env::var("JAVA_HOME").map(|h| PathBuf::from(h).join("bin/java")).unwrap_or_else(|_| "java".into());
    if !loader.is_file() {
        eprintln!("skipped: no {}", loader.display());
        return;
    }
    let cases = corpus();
    let mut bin = Vec::new();
    for c in &cases {
        bin.extend_from_slice(format!("{}\n", c.len()).as_bytes());
        bin.extend_from_slice(c.as_bytes());
    }
    let dir = root.join("rust/target/parity");
    std::fs::create_dir_all(&dir).unwrap();
    let file = dir.join("corpus.bin");
    std::fs::write(&file, &bin).unwrap();
    let out = match Command::new(&java).arg("-cp").arg(&loader).arg(root.join("test-fixtures/MiniTomlParity.java")).arg(&file).output() {
        Ok(o) => o,
        Err(e) => {
            eprintln!("skipped: no java ({e})");
            return;
        }
    };
    assert!(out.status.success(), "{}", String::from_utf8_lossy(&out.stderr));
    let theirs = String::from_utf8(out.stdout).unwrap();
    let theirs: Vec<&str> = theirs.lines().collect();
    assert_eq!(theirs.len(), cases.len());
    let mut bad = 0;
    let (mut parsed, mut refused) = (0, 0);
    for (i, c) in cases.iter().enumerate() {
        let mine = escape(&ours(c));
        if theirs[i].starts_with("refused") {
            refused += 1;
        } else {
            parsed += 1;
        }
        if mine != theirs[i] {
            bad += 1;
            if bad <= 15 {
                eprintln!("case {i}: {:?}\n  java: {}\n  rust: {}", c, theirs[i], mine);
            }
        }
    }
    eprintln!("MiniToml parity: {} cases ({parsed} parsed, {refused} refused), {bad} differ", cases.len());
    assert_eq!(bad, 0);
}
