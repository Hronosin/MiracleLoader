//! The cantor: `miracle scribe sound <name> <file>`. An Ogg Vorbis file that fits is copied as it
//! is; anything else goes through ffmpeg (or oggenc, for wav and flac) into Ogg Vorbis, mono for
//! sounds, stereo for --music. Then sounds.json gets the event, en_us.json its subtitle.

use std::io::Read;
use std::path::Path;
use std::process::{Command, Stdio};

use indexmap::IndexMap;
use miracle_core::error::{At, Fail, Res};
use miracle_core::json::{self, Json};

use crate::files::{self, relativize};
use crate::scribe::{self, Out};
use crate::{heresy, project};

pub struct Ogg {
    codec: String,
    channels: u32,
}

pub fn run(dir: &Path, name: &str, source: &Path, music: bool, title: Option<String>, force: bool) -> Res<i32> {
    if name.is_empty() || !name.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || "_./-".contains(c)) {
        return heresy(format!("'{name}': sound names are lower case, digits, and _ . / - only"));
    }
    if !source.is_file() {
        return heresy(format!("No such file: {}. miracle scribe sound <name> <file>, the file being your sound.", source.display()));
    }
    let p = project::find(dir)?;
    let ns = p.id.replace('-', "_");
    let event = name.replace('/', ".");
    let res = p.dir.join("resources");
    let assets = res.join("assets").join(&ns);
    let sounds = assets.join("sounds");
    let sounds_json = assets.join("sounds.json");

    let mut j: IndexMap<String, Json> = IndexMap::new();
    if sounds_json.exists() {
        if let Json::Obj(m) = json::parse(&files::read(&sounds_json)?).map_err(|e| Fail::io(e.0))? {
            j = m;
        }
    }
    let mut entry: IndexMap<String, Json> = IndexMap::new();
    let mut variants: Vec<Json> = Vec::new();
    if j.contains_key(&event) && !force {
        if let Some(Json::Obj(m)) = j.get(&event) {
            entry = m.clone();
        }
        if let Some(had) = entry.get("sounds") {
            variants.extend(had.arr().iter().cloned());
        }
    }
    let under = |base: &Path, rel: &str| rel.split('/').fold(base.to_path_buf(), |a, s| a.join(s));
    let mut file = name.to_string();
    if !force {
        let mut n = 2;
        while under(&sounds, &format!("{file}.ogg")).exists() {
            file = format!("{name}_{n}");
            n += 1;
        }
    }
    let target = under(&sounds, &format!("{file}.ogg"));
    std::fs::create_dir_all(target.parent().unwrap()).at(&target)?;
    let how = bring(source, &target, music)?;

    let vname = format!("{ns}:{file}");
    let mut variant = IndexMap::new();
    variant.insert("name".to_string(), Json::Str(vname.clone()));
    if music {
        variant.insert("stream".to_string(), Json::Bool(true));
    }
    variants.retain(|v| match v {
        Json::Obj(m) => m.get("name").and_then(Json::as_str) != Some(vname.as_str()),
        Json::Str(s) => *s != vname,
        _ => true,
    });
    variants.push(Json::Obj(variant));
    let count = variants.len();
    entry.insert("sounds".into(), Json::Arr(variants));
    let subtitle_key = format!("subtitles.{ns}.{event}");
    let subtitle = !music || title.is_some();
    if subtitle {
        entry.insert("subtitle".into(), Json::Str(subtitle_key.clone()));
    }
    j.insert(event.clone(), Json::Obj(entry));
    files::write(&sounds_json, &(json::write(&Json::Obj(j)) + "\n"))?;

    println!("  wrote {} ({how})", relativize(&res, &target));
    println!("  wrote {} [{event}, {count} variant{}]", relativize(&res, &sounds_json), if count == 1 { "" } else { "s" });
    if subtitle {
        let mut w = Out { wrote: vec![], kept: vec![], root: res.clone(), force: false };
        let last = &name[name.rfind('/').map(|i| i + 1).unwrap_or(0)..];
        let t = title.clone().unwrap_or_else(|| scribe::pretty(last));
        scribe::lang(&assets.join("lang").join("en_us.json"), &subtitle_key, &t, force || title.is_some(), &mut w)?;
        for f in &w.wrote {
            println!("  wrote {f}");
        }
        for f in &w.kept {
            println!("  kept  {f} (exists; --title to change it)");
        }
    }
    let id = format!("{ns}:{event}");
    println!(
        "It is sung. {id} is a sound now: /playsound {id} master @s, or in code{} (Event Horizon).",
        if music { format!(" Chirp.music(player, \"{id}\")") } else { format!(" Chirp.play(level, where, \"{id}\")") }
    );
    Ok(0)
}

fn channels(n: u32) -> String {
    match n {
        1 => "mono".into(),
        2 => "stereo".into(),
        n => format!("{n} channels"),
    }
}

/// Copies or converts `source` into Ogg Vorbis at `target`; says how.
pub fn bring(source: &Path, target: &Path, music: bool) -> Res<String> {
    let ogg = probe(source)?;
    let want = if music { 2 } else { 1 };
    if let Some(o) = &ogg {
        if o.codec == "vorbis" && (o.channels == 1 || music) {
            files::copy(source, target)?;
            return Ok(format!("Ogg Vorbis, {}, copied as it is", channels(o.channels)));
        }
    }
    let why = match &ogg {
        None => "converted to Ogg Vorbis".to_string(),
        Some(o) if o.codec == "vorbis" => "stereo made mono: only mono sounds come from a place in the world".to_string(),
        Some(o) => format!("Ogg {}{} converted to Vorbis: the game plays Vorbis only", o.codec[..1].to_uppercase(), &o.codec[1..]),
    };
    let tmp = miracle_core::http::part(target);
    let result = (|| -> Res<String> {
        let mut failures = Vec::new();
        let tried = encode(Some(ffmpeg(source, &tmp, want, "libvorbis")), &mut failures)
            || encode(Some(ffmpeg(source, &tmp, want, "vorbis")), &mut failures)
            || encode(oggenc(source, &tmp, want), &mut failures);
        if tried {
            let made = probe(&tmp)?;
            let Some(made) = made.filter(|m| m.codec == "vorbis") else {
                return heresy(format!(
                    "The encoder made something, but not Ogg Vorbis. Convert {} to .ogg (Vorbis) yourself and try again.",
                    files::name(source)
                ));
            };
            std::fs::rename(&tmp, target).map_err(|e| Fail::fs2(&e, &tmp, Some(target)))?;
            let was_vorbis = ogg.as_ref().is_some_and(|o| o.codec == "vorbis");
            return Ok(format!("{why}{}", if was_vorbis { String::new() } else { format!(", {}", channels(made.channels)) }));
        }
        heresy(format!(
            "Can't convert {}: that needs ffmpeg (or oggenc, for wav and flac), and {}.\n  Fedora: sudo dnf install ffmpeg-free; Debian/Ubuntu: sudo apt install ffmpeg; Windows: winget install Gyan.FFmpeg; macOS: brew install ffmpeg.\n  Or give it an .ogg file that's already Vorbis (and mono, unless it's --music).",
            files::name(source),
            if failures.is_empty() { "neither is installed".to_string() } else { failures.join("; ") }
        ))
    })();
    let _ = std::fs::remove_file(&tmp);
    result
}

fn ffmpeg(i: &Path, o: &Path, channels: u32, codec: &str) -> Vec<String> {
    let mut cmd: Vec<String> = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-i"].map(String::from).to_vec();
    cmd.push(i.display().to_string());
    cmd.extend(["-vn", "-map_metadata", "-1", "-ac"].map(String::from));
    cmd.push(channels.to_string());
    cmd.extend(["-c:a".to_string(), codec.to_string()]);
    if codec == "vorbis" {
        cmd.extend(["-strict", "experimental"].map(String::from));
    } else {
        cmd.extend(["-q:a", "5"].map(String::from));
    }
    cmd.extend(["-f".to_string(), "ogg".to_string(), o.display().to_string()]);
    cmd
}

fn oggenc(i: &Path, o: &Path, channels: u32) -> Option<Vec<String>> {
    let n = files::name(i).to_lowercase();
    if ![".wav", ".flac", ".aif", ".aiff"].iter().any(|e| n.ends_with(e)) {
        return None;
    }
    let mut cmd: Vec<String> = ["oggenc", "-Q", "-q", "5", "-o"].map(String::from).to_vec();
    cmd.push(o.display().to_string());
    if channels == 1 {
        cmd.push("--downmix".into());
    }
    cmd.push(i.display().to_string());
    Some(cmd)
}

/// Runs an encoder; false (with why) if it's missing or fails.
fn encode(cmd: Option<Vec<String>>, failures: &mut Vec<String>) -> bool {
    let Some(cmd) = cmd else { return false };
    let child = Command::new(&cmd[0]).args(&cmd[1..]).stdin(Stdio::null()).output();
    let Ok(out) = child else { return false };
    if out.status.success() {
        return true;
    }
    let text = format!("{}{}", String::from_utf8_lossy(&out.stdout), String::from_utf8_lossy(&out.stderr));
    let text = text.trim();
    let code = out.status.code().unwrap_or(-1);
    let last = if text.is_empty() { format!("exit code {code}") } else { text.lines().last().unwrap_or("").to_string() };
    failures.push(format!("{} failed ({last})", cmd[0]));
    false
}

/// The codec and channels of an Ogg file, from its first packet; None if it isn't Ogg.
pub fn probe(file: &Path) -> Res<Option<Ogg>> {
    let mut head = Vec::new();
    std::fs::File::open(file).at(file)?.take(512).read_to_end(&mut head).at(file)?;
    let n = head.len();
    if n < 28 || &head[..4] != b"OggS" {
        return Ok(None);
    }
    let segments = head[26] as usize;
    let at = 27 + segments;
    let unknown = || Some(Ogg { codec: "unknown".into(), channels: 0 });
    if at + 16 > n {
        return Ok(unknown());
    }
    if head[at] == 1 && &head[at + 1..at + 7] == b"vorbis" {
        return Ok(Some(Ogg { codec: "vorbis".into(), channels: head[at + 11] as u32 }));
    }
    if &head[at..at + 8] == b"OpusHead" {
        return Ok(Some(Ogg { codec: "opus".into(), channels: head[at + 9] as u32 }));
    }
    if &head[at + 1..at + 5] == b"FLAC" {
        return Ok(Some(Ogg { codec: "flac".into(), channels: 0 }));
    }
    if &head[at..at + 8] == b"Speex   " {
        return Ok(Some(Ogg { codec: "speex".into(), channels: 0 }));
    }
    Ok(unknown())
}
