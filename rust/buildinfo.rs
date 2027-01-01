// Shared by the build scripts of miracle-cli and miracle-installer (include!-ed, not a crate).
// What a binary says about where it came from: the Git commit it was built from (MIRACLE_COMMIT,
// else `git rev-parse HEAD`, with "+dirty" when the tree had changes), as MIRACLE_COMMIT for the
// code, and on Windows in the file's properties (Details: product version and comments), so anyone
// can find the source of the exe they have. The file's own SHA-256 can't be inside it; it's in the
// release's SHA256SUMS and notes, and GitHub's attestation ties the two together.

#[allow(dead_code)]
fn commit() -> String {
    println!("cargo:rerun-if-env-changed=MIRACLE_COMMIT");
    if let Ok(c) = std::env::var("MIRACLE_COMMIT") {
        if !c.trim().is_empty() {
            return c.trim().to_string();
        }
    }
    let git = |args: &[&str]| {
        std::process::Command::new("git")
            .args(args)
            .output()
            .ok()
            .filter(|o| o.status.success())
            .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
    };
    // built again when the commit moves (HEAD, the branch it's on) or the tree changes (the index)
    for what in ["HEAD", "index"] {
        if let Some(p) = git(&["rev-parse", "--path-format=absolute", "--git-path", what]) {
            println!("cargo:rerun-if-changed={p}");
        }
    }
    if let Some(r) = git(&["symbolic-ref", "-q", "HEAD"]) {
        if let Some(p) = git(&["rev-parse", "--path-format=absolute", "--git-path", &r]) {
            println!("cargo:rerun-if-changed={p}");
        }
    }
    match git(&["rev-parse", "HEAD"]) {
        Some(head) if !head.is_empty() => {
            let dirty = git(&["status", "--porcelain", "--untracked-files=no"]).is_some_and(|s| !s.is_empty());
            if dirty {
                format!("{head}+dirty")
            } else {
                head
            }
        }
        _ => "unknown".to_string(),
    }
}

/// A Windows version resource (Properties, Details), written as .rc text: `extra` is anything else
/// the .rc needs (an icon, a manifest), with absolute paths.
#[allow(dead_code)]
fn version_rc(version: &str, commit: &str, description: &str, file: &str, extra: &str) -> String {
    let mut n = version.split(|c: char| !c.is_ascii_digit()).filter(|s| !s.is_empty()).map(|s| s.parse::<u16>().unwrap_or(0));
    let (a, b, c) = (n.next().unwrap_or(0), n.next().unwrap_or(0), n.next().unwrap_or(0));
    let q = |s: &str| s.replace('"', "\"\"");
    format!(
        r#"{extra}
1 VERSIONINFO
FILEVERSION {a},{b},{c},0
PRODUCTVERSION {a},{b},{c},0
FILEOS 0x40004
FILETYPE 0x1
BEGIN
  BLOCK "StringFileInfo"
  BEGIN
    BLOCK "040904b0"
    BEGIN
      VALUE "CompanyName", "MiracleLoader"
      VALUE "FileDescription", "{description}"
      VALUE "FileVersion", "{version}"
      VALUE "ProductName", "MiracleLoader"
      VALUE "ProductVersion", "{version} (commit {commit})"
      VALUE "OriginalFilename", "{file}"
      VALUE "LegalCopyright", "MIT License"
      VALUE "Comments", "Built from https://github.com/Hronosin/MiracleLoader/commit/{commit}"
    END
  END
  BLOCK "VarFileInfo"
  BEGIN
    VALUE "Translation", 0x409, 1200
  END
END
"#,
        description = q(description),
        file = q(file),
        version = q(version),
        commit = q(commit),
    )
}
