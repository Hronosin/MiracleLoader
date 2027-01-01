//! `miracle scribe item|block|entity|fluid|particle|nebula <name>` (alias `assets`), and
//! `scribe sound` (see cantor.rs): the files a new thing needs besides code.

use std::collections::BTreeMap;
use std::path::Path;

use indexmap::IndexMap;
use miracle_core::error::{At, Res};
use miracle_core::json::{self, Json};
use miracle_core::jstr;

use crate::files::{self, relativize};
use crate::{heresy, project};

fn valid_name(name: &str) -> bool {
    !name.is_empty() && name.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || "_./-".contains(c))
}

pub fn run(dir: &Path, args: &[String], title: Option<String>, egg: Option<String>, model: bool, music: bool, force: bool) -> Res<i32> {
    if args.first().map(String::as_str) == Some("sound") {
        if args.len() != 3 {
            return heresy("scribe sound <name> <file>: what to call it, and the sound file (wav, mp3, flac, ogg...)");
        }
        if egg.is_some() || model {
            return heresy("--egg and --model are for entities; a sound has neither");
        }
        return crate::cantor::run(dir, &args[1], Path::new(&args[2]), music, title, force);
    }
    if music {
        return heresy("--music is for sounds: miracle scribe sound <name> <file> --music");
    }
    if args.len() < 2 || !["item", "block", "entity", "particle", "nebula", "fluid"].contains(&args[0].as_str()) {
        return heresy(
            "scribe what? miracle scribe item <name>, block <name>, entity <name>, fluid <name>, particle <name>, nebula <name>, or sound <name> <file>",
        );
    }
    if egg.is_some() && args[0] != "entity" {
        return heresy("--egg is for entities: their spawn egg can borrow a vanilla one's look");
    }
    if model && args[0] != "entity" {
        return heresy("--model is for entities: a Blockbench geometry and a texture to paint over");
    }
    if let Some(e) = &egg {
        if !e.is_empty() && !e.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_') {
            return heresy(format!("--egg {e}: a vanilla entity's name, like zombie or pig"));
        }
    }
    let p = project::find(dir)?;
    let kind = args[0].as_str();
    let name = args[1].as_str();
    if !valid_name(name) {
        return heresy(format!("'{name}': ids are lower case, digits, and _ . / - only"));
    }
    let ns = p.id.replace('-', "_");
    let id = format!("{ns}:{name}");
    let pretty_name = title.clone().unwrap_or_else(|| pretty(name));
    let res = p.dir.join("resources");
    let assets = res.join("assets").join(&ns);
    let mut w = Out { wrote: vec![], kept: vec![], root: res.clone(), force };
    let under = |base: &Path, rel: &str| rel.split('/').fold(base.to_path_buf(), |a, s| a.join(s));

    match kind {
        "particle" => {
            w.write(&under(&assets, &format!("particles/{name}.json")), &format!("{{\n  \"textures\": [ \"{id}\" ]\n}}\n"))?;
            w.png(&under(&assets, &format!("textures/particle/{name}.png")), glow())?;
            w.print();
            println!("It is written. {id} has its scripture; now make it in code (Event Horizon): Hawking.radiation(\"{id}\"). More pictures in the list play one after another with .animated().");
            return Ok(0);
        }
        "nebula" => {
            w.write(&under(&assets, &format!("particle_effects/{name}.json")), &NEBULA.replace("__ID__", &id).replace("__NAME__", name))?;
            w.png(&under(&assets, &format!("textures/particle/{name}.png")), glow())?;
            w.print();
            println!("It is written. {id} has its scripture; now make it in code (Event Horizon): Hawking.nebula(\"{id}\"). Snowstorm's export can take the file's place as it is.");
            return Ok(0);
        }
        "fluid" => {
            w.write(&under(&assets, &format!("blockstates/{name}.json")), &format!("{{\n  \"variants\": {{ \"\": {{ \"model\": \"{ns}:block/{name}\" }} }}\n}}\n"))?;
            w.write(&under(&assets, &format!("models/block/{name}.json")), "{\n  \"textures\": { \"particle\": \"minecraft:block/water_still\" }\n}\n")?;
            w.write(
                &under(&assets, &format!("items/{name}_bucket.json")),
                "{\n  \"model\": { \"type\": \"minecraft:model\", \"model\": \"minecraft:item/water_bucket\" }\n}\n",
            )?;
            tag(&res.join("data").join("minecraft").join("tags").join("fluid").join("water.json"), &[id.clone(), format!("{ns}:flowing_{name}")], &mut w)?;
            let lang_file = assets.join("lang").join("en_us.json");
            lang(&lang_file, &format!("block.{ns}.{}", name.replace('/', ".")), &pretty_name, force, &mut w)?;
            lang(&lang_file, &format!("item.{ns}.{}_bucket", name.replace('/', ".")), &format!("{pretty_name} Bucket"), force, &mut w)?;
            w.print();
            println!("It is written. {id} has its scripture; now make it in code: Creation.fluid(\"{name}\"). It swims like water: data/minecraft/tags/fluid/water.json says so (lava.json makes it burn). The bucket borrows the water bucket's look until it has its own.");
            return Ok(0);
        }
        "item" => {
            w.write(&under(&assets, &format!("items/{name}.json")), &format!("{{\n  \"model\": {{ \"type\": \"minecraft:model\", \"model\": \"{ns}:item/{name}\" }}\n}}\n"))?;
            w.write(
                &under(&assets, &format!("models/item/{name}.json")),
                &format!("{{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {{ \"layer0\": \"{ns}:item/{name}\" }}\n}}\n"),
            )?;
            w.png(&under(&assets, &format!("textures/item/{name}.png")), texture(&id, false))?;
        }
        "entity" => {
            if model {
                w.write(&under(&assets, &format!("geo/{name}.geo.json")), &BIPED.replace("__ID__", &name.replace('/', ".")))?;
                w.png(&under(&assets, &format!("textures/entity/{name}.png")), skin(&id))?;
            }
            let egg_name = format!("{name}_spawn_egg");
            match &egg {
                Some(e) if e.is_empty() => {} // --no-egg: a projectile or the like. Just its name.
                Some(e) => w.write(
                    &under(&assets, &format!("items/{egg_name}.json")),
                    &format!("{{\n  \"model\": {{ \"type\": \"minecraft:model\", \"model\": \"minecraft:item/{e}_spawn_egg\" }}\n}}\n"),
                )?,
                None => {
                    w.write(
                        &under(&assets, &format!("items/{egg_name}.json")),
                        &format!("{{\n  \"model\": {{ \"type\": \"minecraft:model\", \"model\": \"{ns}:item/{egg_name}\" }}\n}}\n"),
                    )?;
                    w.write(
                        &under(&assets, &format!("models/item/{egg_name}.json")),
                        &format!("{{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {{ \"layer0\": \"{ns}:item/{egg_name}\" }}\n}}\n"),
                    )?;
                    w.png(&under(&assets, &format!("textures/item/{egg_name}.png")), texture(&id, false))?;
                }
            }
            if egg.as_deref() != Some("") {
                w.write(&under(&res, &format!("data/{ns}/loot_table/entities/{name}.json")), "{\n  \"type\": \"minecraft:entity\",\n  \"pools\": []\n}\n")?;
                lang(&assets.join("lang").join("en_us.json"), &format!("item.{ns}.{}", egg_name.replace('/', ".")), &format!("{pretty_name} Spawn Egg"), force, &mut w)?;
            }
        }
        _ => {
            w.write(&under(&assets, &format!("blockstates/{name}.json")), &format!("{{\n  \"variants\": {{ \"\": {{ \"model\": \"{ns}:block/{name}\" }} }}\n}}\n"))?;
            w.write(
                &under(&assets, &format!("models/block/{name}.json")),
                &format!("{{\n  \"parent\": \"minecraft:block/cube_all\",\n  \"textures\": {{ \"all\": \"{ns}:block/{name}\" }}\n}}\n"),
            )?;
            w.write(&under(&assets, &format!("items/{name}.json")), &format!("{{\n  \"model\": {{ \"type\": \"minecraft:model\", \"model\": \"{ns}:block/{name}\" }}\n}}\n"))?;
            w.png(&under(&assets, &format!("textures/block/{name}.png")), texture(&id, true))?;
            w.write(
                &under(&res, &format!("data/{ns}/loot_table/blocks/{name}.json")),
                &format!(
                    "{{\n  \"type\": \"minecraft:block\",\n  \"pools\": [\n    {{\n      \"rolls\": 1,\n      \"entries\": [ {{ \"type\": \"minecraft:item\", \"name\": \"{id}\" }} ],\n      \"conditions\": [ {{ \"condition\": \"minecraft:survives_explosion\" }} ]\n    }}\n  ]\n}}\n"
                ),
            )?;
        }
    }
    let prefix = match kind {
        "item" => "item.",
        "block" => "block.",
        _ => "entity.",
    };
    lang(&assets.join("lang").join("en_us.json"), &format!("{prefix}{ns}.{}", name.replace('/', ".")), &pretty_name, force, &mut w)?;
    w.print();
    println!(
        "It is written. {id} has its scripture; now make it in code: Creation.{kind}(\"{name}\", ...){}{}.{}",
        if model { ".sculpted()" } else { "" },
        if kind == "entity" && egg.as_deref() != Some("") { ".spawnEgg()" } else { "" },
        if model { format!(" Open geo/{name}.geo.json in Blockbench to reshape it.") } else { String::new() }
    );
    Ok(0)
}

pub struct Out {
    pub wrote: Vec<String>,
    pub kept: Vec<String>,
    pub root: std::path::PathBuf,
    pub force: bool,
}

impl Out {
    fn write(&mut self, file: &Path, text: &str) -> Res<()> {
        if file.exists() && !self.force {
            self.kept.push(relativize(&self.root, file));
            return Ok(());
        }
        files::write(file, text)?;
        self.wrote.push(relativize(&self.root, file));
        Ok(())
    }

    fn png(&mut self, file: &Path, img: Image) -> Res<()> {
        if file.exists() && !self.force {
            self.kept.push(relativize(&self.root, file));
            return Ok(());
        }
        std::fs::create_dir_all(file.parent().unwrap()).at(file)?;
        std::fs::write(file, img.png()).at(file)?;
        self.wrote.push(relativize(&self.root, file));
        Ok(())
    }

    fn print(&self) {
        for f in &self.wrote {
            println!("  wrote {f}");
        }
        for f in &self.kept {
            println!("  kept  {f} (exists; --force to overwrite)");
        }
    }
}

/// Adds ids to a tag file, keeping what's there.
fn tag(file: &Path, ids: &[String], w: &mut Out) -> Res<()> {
    let mut values: Vec<Json> = Vec::new();
    if file.exists() {
        let j = json::parse(&files::read(file)?).map_err(|e| miracle_core::error::Fail::io(e.0))?;
        if let Some(v) = j.get(&["values"]) {
            values.extend(v.arr().iter().cloned());
        }
    }
    let has = |values: &Vec<Json>, id: &str| values.iter().any(|v| v.as_str() == Some(id));
    if ids.iter().all(|id| has(&values, id)) {
        w.kept.push(relativize(&w.root, file));
        return Ok(());
    }
    for id in ids {
        if !has(&values, id) {
            values.push(Json::Str(id.clone()));
        }
    }
    let t = Json::object([("replace", Json::Bool(false)), ("values", Json::Arr(values))]);
    files::write(file, &json::write(&t))?;
    w.wrote.push(relativize(&w.root, file));
    Ok(())
}

/// Adds one name to en_us.json, keeping the others (sorted, as a TreeMap).
pub fn lang(file: &Path, key: &str, value: &str, force: bool, w: &mut Out) -> Res<()> {
    let mut entries: BTreeMap<Utf16Key, String> = BTreeMap::new();
    if file.exists() {
        let j = json::parse(&files::read(file)?).map_err(|e| miracle_core::error::Fail::io(e.0))?;
        let empty = IndexMap::new();
        for (k, v) in j.obj().unwrap_or(&empty) {
            entries.insert(Utf16Key(k.clone()), v.java_string());
        }
        if entries.contains_key(&Utf16Key(key.to_string())) && !force {
            w.kept.push(format!("{} [{key}]", relativize(&w.root, file)));
            return Ok(());
        }
    }
    entries.insert(Utf16Key(key.to_string()), value.to_string());
    let mut sb = String::from("{\n");
    let n = entries.len();
    for (i, (k, v)) in entries.iter().enumerate() {
        sb.push_str(&format!("  {}: {}{}", quote(&k.0), quote(v), if i + 1 < n { ",\n" } else { "\n" }));
    }
    sb.push_str("}\n");
    files::write(file, &sb)?;
    w.wrote.push(format!("{} [{key}]", relativize(&w.root, file)));
    Ok(())
}

/// A string key ordered as Java's String.compareTo (by UTF-16 units).
#[derive(PartialEq, Eq)]
struct Utf16Key(String);

impl PartialOrd for Utf16Key {
    fn partial_cmp(&self, o: &Self) -> Option<std::cmp::Ordering> {
        Some(self.cmp(o))
    }
}

impl Ord for Utf16Key {
    fn cmp(&self, o: &Self) -> std::cmp::Ordering {
        self.0.encode_utf16().cmp(o.0.encode_utf16())
    }
}

fn quote(s: &str) -> String {
    format!("\"{}\"", s.replace('\\', "\\\\").replace('"', "\\\"").replace('\n', "\\n"))
}

pub fn pretty(name: &str) -> String {
    let last = &name[name.rfind('/').map(|i| i + 1).unwrap_or(0)..];
    last.split(['_', '.', '-']).filter(|w| !w.is_empty()).map(|w| format!("{}{}", w[..1].to_uppercase(), &w[1..])).collect::<Vec<_>>().join(" ")
}

// --- pictures ------------------------------------------------------------------------------

/// ARGB pixels, written as an RGBA PNG (what ImageIO makes of TYPE_INT_ARGB).
pub struct Image {
    w: u32,
    h: u32,
    px: Vec<u32>,
}

impl Image {
    fn new(w: u32, h: u32) -> Image {
        Image { w, h, px: vec![0; (w * h) as usize] }
    }

    fn set(&mut self, x: i32, y: i32, argb: u32) {
        self.px[(y as u32 * self.w + x as u32) as usize] = argb;
    }

    pub fn png(&self) -> Vec<u8> {
        let mut raw = Vec::with_capacity(((self.w * 4 + 1) * self.h) as usize);
        for y in 0..self.h {
            raw.push(0);
            for x in 0..self.w {
                let p = self.px[(y * self.w + x) as usize];
                raw.extend_from_slice(&[(p >> 16) as u8, (p >> 8) as u8, p as u8, (p >> 24) as u8]);
            }
        }
        let mut z = flate2::write::ZlibEncoder::new(Vec::new(), flate2::Compression::default());
        std::io::Write::write_all(&mut z, &raw).unwrap();
        let data = z.finish().unwrap();
        let mut out = b"\x89PNG\r\n\x1a\n".to_vec();
        let mut ihdr = Vec::new();
        ihdr.extend_from_slice(&self.w.to_be_bytes());
        ihdr.extend_from_slice(&self.h.to_be_bytes());
        ihdr.extend_from_slice(&[8, 6, 0, 0, 0]);
        chunk(&mut out, b"IHDR", &ihdr);
        chunk(&mut out, b"IDAT", &data);
        chunk(&mut out, b"IEND", &[]);
        out
    }
}

fn chunk(out: &mut Vec<u8>, kind: &[u8; 4], data: &[u8]) {
    out.extend_from_slice(&(data.len() as u32).to_be_bytes());
    out.extend_from_slice(kind);
    out.extend_from_slice(data);
    let mut crc = flate2::Crc::new();
    crc.update(kind);
    crc.update(data);
    out.extend_from_slice(&crc.sum().to_be_bytes());
}

fn clamp(v: i32) -> u32 {
    v.clamp(0, 255) as u32
}

fn rgb(r: i32, g: i32, b: i32) -> u32 {
    0xFF000000 | clamp(r) << 16 | clamp(g) << 8 | clamp(b)
}

/// A 16x16 placeholder, coloured by the id: a gem for items, a framed tile for blocks.
fn texture(id: &str, block: bool) -> Image {
    let h = jstr::hash_code(id);
    let r = 96 + jstr::floor_mod(h as i64, 160) as i32;
    let g = 96 + jstr::floor_mod((h >> 8) as i64, 160) as i32;
    let b = 96 + jstr::floor_mod((h >> 16) as i64, 160) as i32;
    let mut img = Image::new(16, 16);
    for y in 0..16 {
        for x in 0..16 {
            let argb = if block {
                let edge = x == 0 || y == 0 || x == 15 || y == 15;
                let shade = if edge { 60 } else { ((x * 7 + y * 13i32).wrapping_add(h) & 15) * 3 };
                rgb(r - shade, g - shade, b - shade)
            } else {
                let d = (x - 7i32).abs() + (y - 7i32).abs();
                if d > 6 {
                    0
                } else if d == 6 {
                    rgb(r / 3, g / 3, b / 3)
                } else {
                    rgb(r + (6 - d) * 8, g + (6 - d) * 8, b + (6 - d) * 8)
                }
            };
            img.set(x, y, argb);
        }
    }
    img
}

/// An 8x8 soft white dot, see-through at the rim.
fn glow() -> Image {
    let mut img = Image::new(8, 8);
    for y in 0..8 {
        for x in 0..8 {
            let d = ((x as f64 - 3.5).hypot(y as f64 - 3.5)) / 4.0;
            let a = clamp((255.0 * (1.0 - d * d).max(0.0)).round() as i32);
            img.set(x, y, a << 24 | 0xFFFFFF);
        }
    }
    img
}

/// A 64x64 placeholder skin for the biped.
fn skin(id: &str) -> Image {
    let h = jstr::hash_code(id);
    let r = 80 + jstr::floor_mod(h as i64, 140) as i32;
    let g = 80 + jstr::floor_mod((h >> 8) as i64, 140) as i32;
    let b = 80 + jstr::floor_mod((h >> 16) as i64, 140) as i32;
    let mut img = Image::new(64, 64);
    let boxes = [[0, 0, 8, 8, 8, 30], [16, 16, 8, 12, 4, 0], [40, 16, 4, 12, 4, -20], [0, 16, 4, 12, 4, -40]];
    let fill = |img: &mut Image, x: i32, y: i32, w: i32, h: i32, argb: u32| {
        for j in y..y + h {
            for i in x..x + w {
                img.set(i, j, argb);
            }
        }
    };
    for [u, v, w, ht, d, shade] in boxes {
        fill(&mut img, u + d, v, 2 * w, d, rgb(r + shade + 15, g + shade + 15, b + shade + 15));
        fill(&mut img, u, v + d, 2 * d + 2 * w, ht, rgb(r + shade, g + shade, b + shade));
        fill(&mut img, u + d, v + d, w, ht, rgb(r + shade + 8, g + shade + 8, b + shade + 8));
    }
    let black = rgb(20, 20, 20);
    for [x, y] in [[9, 12], [10, 12], [13, 12], [14, 12], [10, 14], [11, 14], [12, 14], [13, 14]] {
        img.set(x, y, black);
    }
    img
}

const NEBULA: &str = r##"{
  "format_version": "1.10.0",
  "particle_effect": {
    "description": {
      "identifier": "__ID__",
      "basic_render_parameters": {"material": "particles_blend", "texture": "textures/particle/__NAME__"}
    },
    "components": {
      "minecraft:emitter_rate_steady": {"spawn_rate": 30, "max_particles": 100},
      "minecraft:emitter_lifetime_once": {"active_time": 2},
      "minecraft:emitter_shape_disc": {"radius": 0.5, "plane_normal": "y", "direction": [0, 1, 0]},
      "minecraft:particle_initial_speed": "math.random(0.5, 1.5)",
      "minecraft:particle_lifetime_expression": {"max_lifetime": "math.random(1, 2)"},
      "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, 0.5, 0], "linear_drag_coefficient": 1},
      "minecraft:particle_appearance_billboard": {
        "size": ["0.12 * (1 - v.particle_age / v.particle_lifetime)", "0.12 * (1 - v.particle_age / v.particle_lifetime)"],
        "facing_camera_mode": "lookat_xyz",
        "uv": {"texture_width": 8, "texture_height": 8, "uv": [0, 0], "uv_size": [8, 8]}
      },
      "minecraft:particle_appearance_tinting": {
        "color": {"interpolant": "v.particle_age / v.particle_lifetime",
                  "gradient": {"0.0": "#FFFFE080", "1.0": "#00FF4020"}}
      }
    }
  }
}
"##;

const BIPED: &str = "{
\t\"format_version\": \"1.12.0\",
\t\"minecraft:geometry\": [
\t\t{
\t\t\t\"description\": {\"identifier\": \"geometry.__ID__\", \"texture_width\": 64, \"texture_height\": 64},
\t\t\t\"bones\": [
\t\t\t\t{\"name\": \"body\", \"pivot\": [0, 24, 0], \"cubes\": [{\"origin\": [-4, 12, -2], \"size\": [8, 12, 4], \"uv\": [16, 16]}]},
\t\t\t\t{\"name\": \"head\", \"parent\": \"body\", \"pivot\": [0, 24, 0], \"cubes\": [{\"origin\": [-4, 24, -4], \"size\": [8, 8, 8], \"uv\": [0, 0]}]},
\t\t\t\t{\"name\": \"rightArm\", \"parent\": \"body\", \"pivot\": [-5, 22, 0], \"cubes\": [{\"origin\": [-8, 12, -2], \"size\": [4, 12, 4], \"uv\": [40, 16]}]},
\t\t\t\t{\"name\": \"leftArm\", \"parent\": \"body\", \"pivot\": [5, 22, 0], \"mirror\": true, \"cubes\": [{\"origin\": [4, 12, -2], \"size\": [4, 12, 4], \"uv\": [40, 16]}]},
\t\t\t\t{\"name\": \"rightLeg\", \"pivot\": [-1.9, 12, 0], \"cubes\": [{\"origin\": [-3.9, 0, -2], \"size\": [4, 12, 4], \"uv\": [0, 16]}]},
\t\t\t\t{\"name\": \"leftLeg\", \"pivot\": [1.9, 12, 0], \"mirror\": true, \"cubes\": [{\"origin\": [-0.1, 0, -2], \"size\": [4, 12, 4], \"uv\": [0, 16]}]}
\t\t\t]
\t\t}
\t]
}
";

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn names() {
        assert_eq!(pretty("holy_wafer"), "Holy Wafer");
        assert_eq!(pretty("mobs/ghoul-king"), "Ghoul King");
    }

    #[test]
    fn png_header() {
        let p = texture("a:b", true).png();
        assert_eq!(&p[..8], b"\x89PNG\r\n\x1a\n");
        assert_eq!(&p[16..24], &[0, 0, 0, 16, 0, 0, 0, 16]);
    }
}
