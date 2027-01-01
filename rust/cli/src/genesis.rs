//! `miracle genesis my-mod`: in the beginning there was nothing. Then there was a mod.

use std::path::Path;

use miracle_core::error::Res;
use miracle_core::mojang;

use crate::files::{self, normalize};
use crate::{heresy, project};

const TEMPLATES: [(&str, &str, &str); 5] = [
    ("aura", "RWBY: an Aura shield that soaks hits until it breaks, then regenerates", include_str!("../../../tools/cli/resources/templates/aura.java.txt")),
    ("stylish", "Devil May Cry: a style meter from D to SSS", include_str!("../../../tools/cli/resources/templates/stylish.java.txt")),
    ("zandatsu", "Metal Gear Rising: sneak-kills heal you, nanomachines cheat death", include_str!("../../../tools/cli/resources/templates/zandatsu.java.txt")),
    ("you-died", "Dark Souls: YOU DIED, a death tally, VICTORY ACHIEVED on bosses", include_str!("../../../tools/cli/resources/templates/you-died.java.txt")),
    ("grace", "Elden Ring: Rise, Tarnished; messages on the ground; GREAT ENEMY FELLED", include_str!("../../../tools/cli/resources/templates/grace.java.txt")),
];

pub fn list_templates() {
    println!("Templates (miracle genesis <name> --template <template>):");
    println!("  (none)      the default: a little of every part of the library");
    for (k, v, _) in TEMPLATES {
        println!("  {k}{}{v}", " ".repeat(1.max(12usize.saturating_sub(k.len()))));
    }
    println!("  --ascetic   no library at all, just RGCT and you");
}

/// The mod id a name makes: lower case, [a-z0-9_-], starting with a letter, no trailing - or _.
pub fn id_of(name: &str) -> String {
    let lower: String = name
        .chars()
        .flat_map(|c| java_lower(c))
        .map(|c| if c.is_ascii_lowercase() || c.is_ascii_digit() || c == '_' || c == '-' { c } else { '-' })
        .collect();
    let start = lower.find(|c: char| c.is_ascii_lowercase()).unwrap_or(lower.len());
    let mut id = lower[start..].trim_end_matches(['-', '_']).to_string();
    if id.encode_utf16().count() > 64 {
        id = id[..64].trim_end_matches(['-', '_']).to_string();
    }
    id
}

/// `toLowerCase(Locale.ROOT)` of one char (each UTF-16 unit of the result becomes a '-' if it isn't [a-z0-9_-]).
fn java_lower(c: char) -> Vec<char> {
    let lower: String = c.to_lowercase().collect();
    // Java works on UTF-16: a character outside the BMP is two units, two dashes
    lower.chars().flat_map(|l| if (l as u32) > 0xFFFF { vec![l, l] } else { vec![l] }).collect()
}

fn camel(id: &str) -> String {
    id.split(['-', '_']).filter(|w| !w.is_empty()).map(|w| format!("{}{}", w[..1].to_uppercase(), &w[1..])).collect()
}

pub fn create(
    where_: &Path,
    name: &str,
    pkg: Option<String>,
    minecraft: Option<String>,
    ascetic: bool,
    template: Option<String>,
    horizon: bool,
) -> Res<()> {
    let tpl = match &template {
        Some(t) => match TEMPLATES.iter().find(|(k, _, _)| k == t) {
            Some((_, _, body)) => Some(*body),
            None => {
                return heresy(format!(
                    "No template called '{t}'. There's {} (miracle genesis --templates describes them).",
                    TEMPLATES.iter().map(|t| t.0).collect::<Vec<_>>().join(", ")
                ))
            }
        },
        None => None,
    };
    if template.is_some() && ascetic {
        return heresy("--ascetic and --template: the templates all use the library. Pick one.");
    }
    let dir = normalize(&files::absolute(&where_.join(name)));
    if dir.exists() && (!dir.is_dir() || std::fs::read_dir(&dir).map(|mut r| r.next().is_some()).unwrap_or(true)) {
        return heresy(format!("{} already exists and isn't empty. Creation happens ex nihilo.", dir.display()));
    }
    let id = id_of(name);
    if id.encode_utf16().count() < 2 {
        return heresy(format!("'{name}' makes a poor mod id: use at least two letters."));
    }
    let cls = camel(&id);
    let title = id.split(['-', '_']).filter(|w| !w.is_empty()).map(|w| format!("{}{}", w[..1].to_uppercase(), &w[1..])).collect::<Vec<_>>().join(" ");
    let pkg = pkg.unwrap_or_else(|| format!("com.example.{}", id.chars().filter(|c| c.is_ascii_lowercase() || c.is_ascii_digit()).collect::<String>()));
    let minecraft = match minecraft {
        Some(m) => m,
        None => default_minecraft(),
    };

    let src = pkg.split('.').fold(dir.join("src"), |p, part| p.join(part));
    for d in [&src, &dir.join("resources"), &dir.join("fallback")] {
        std::fs::create_dir_all(d).map_err(|e| miracle_core::error::Fail::fs(&e, d))?;
    }
    let user = std::env::var("USER").or_else(|_| std::env::var("USERNAME")).unwrap_or_else(|_| "you".into());
    let depends = if ascetic {
        ""
    } else if horizon {
        "depends = [\"miracle-toolchain>=1.0.0\", \"event-horizon>=1.0.0\"]\n"
    } else {
        "depends = [\"miracle-toolchain>=1.0.0\"]\n"
    };
    files::write(
        &dir.join(project::MOD_FILE),
        &format!(
            "id = \"{id}\"
name = \"{title}\"
version = \"0.1.0\"
entrypoint = \"{pkg}.{cls}\"
authors = [\"{user}\"]
# icon = \"icon.png\"   # a square PNG (128x128 is plenty) in resources/, for launchers and Modrinth
# What mod lists and launchers show (bake writes an mcmod.info from these for Prism):
# description = \"One short sentence: what it does.\"
# license = \"MIT\"
# links = {{ homepage = \"https://...\", source = \"https://...\", issues = \"https://...\" }}
# contributors = [\"Someone: what they did\"]
{depends}"
        ),
    )?;
    files::write(
        &dir.join(project::PROJECT_FILE),
        &format!(
            "# What you write and compile against. Must be unobfuscated (26.1+), so names are readable.
minecraft = \"{minecraft}\"

# Versions miracle bake checks the mod against, and fetches everything for by itself.
# \"26.2\" is one version; \"26.*\" every 26.x release; \">=1.21.11\" every release from then on;
# \"latest\" the latest release. Obfuscated ones (1.21.11 and older) get a baked variant;
# fill any holes in fallback/<version>/src.
targets = [\"{minecraft}\", \"26.*\", \"1.21.11\"]

# Where miracle ascend publishes (uncomment what you use).
# modrinth = \"your-project-slug\"
# modrinth_loaders = [\"miracle\"]
# github = \"you/your-repo\"

# bake writes an mcmod.info from miracle.mod.toml, so launchers (Prism, MultiMC) show the
# mod's name, version, description and icon. Not wanted? (fun name: reflection)
# launcher_mirror = false
"
        ),
    )?;
    let code = match tpl {
        Some(body) => body.replace("__PACKAGE__", &pkg).replace("__CLASS__", &cls).replace("__ID__", &id),
        None => (if ascetic { ASCETIC } else { BLESSED }).replace("%1$s", &pkg).replace("%2$s", &cls).replace("%3$s", &id),
    };
    files::write(&src.join(format!("{cls}.java")), &code)?;
    files::write(
        &dir.join(".gitignore"),
        "build/\nrun/\n# IDE files (miracle scriptorium)\n.idea/\n*.iml\n.project\n.classpath\n.settings/\n.vscode/\n",
    )?;
    files::write(
        &dir.join("fallback").join("README.md"),
        "# Fallbacks

When `miracle bake` reports a hole for a target version, put the one method that must
differ there into `fallback/<version>/src/`, as a partial class with the same name.
See MiracleLoader's README, \"Fallback functions\".
",
    )?;
    files::write(
        &dir.join("README.md"),
        &format!(
            "# {title}

A MiracleLoader mod.

    miracle bake            # compile, check against every target, bake
    miracle pray client     # play it (offline, singleplayer)
    miracle pray server     # host it
"
        ),
    )?;
    println!("In the beginning there was nothing. Then there was {title}.");
    println!("  {}/  ({id}, Minecraft {minecraft})", files::relativize(&normalize(&files::absolute(where_)), &dir));
    println!("Next: cd {name} && miracle pray client");
    Ok(())
}

fn default_minecraft() -> String {
    match (|| -> Res<Option<String>> {
        let latest = mojang::latest_release()?;
        Ok((!mojang::version(&latest)?.obfuscated()).then_some(latest))
    })() {
        Ok(Some(l)) => l,
        Ok(None) => "26.2".into(),
        Err(miracle_core::error::Fail::Silent { explained, .. }) => {
            println!("(couldn't ask Mojang for the latest version: {explained})");
            "26.2".into()
        }
        Err(_) => "26.2".into(),
    }
}

const BLESSED: &str = r#"package %1$s;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.toolchain.Blessings;
import io.github.hronosin.miracle.toolchain.Commandments;
import io.github.hronosin.miracle.toolchain.Omens;
import io.github.hronosin.miracle.toolchain.Sermons;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * Let there be mod. Everything happens in onLaunch(): at startup MiracleToolChain reads
 * this class, sees what it uses, and patches exactly that.
 */
public final class %2$s implements MiracleMod {

    @Override
    public void onLaunch() {
        // Settings: written to config/%3$s.toml the first time, with these defaults.
        Commandments config = Commandments.mine();
        double jump = config.number("jump_multiplier", 1.25, "How high players jump. 1 = vanilla.");

        // Things that happen.
        Omens.playerJoined(player -> player.sendSystemMessage(Component.literal("Let there be %3$s.")));

        // Well-known values. multiply, not set: it stacks with other mods.
        Blessings.jumpPower().forPlayers().multiply(jump);

        // Commands: /%3$s
        Sermons.preach(d -> d.register(Commands.literal("%3$s").executes(c -> {
            Sermons.reply(c.getSource(), "Amen.");
            return 1;
        })));
    }
}
"#;

const ASCETIC: &str = r#"package %1$s;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.entity.player.Player;

/** Let there be mod. */
public final class %2$s implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        // Players jump a quarter higher. multiply, not set: it stacks with other mods.
        rgct.target("net.minecraft.world.entity.LivingEntity")
                .method("getJumpPower", "()F")
                .interceptReturn(ctx -> {
                    if (ctx.self() instanceof Player) {
                        ctx.multiplyReturnValue(1.25f);
                    }
                });
    }

    @Override
    public void onLaunch() {
        System.out.println("[%3$s] Let there be mod.");
    }
}
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ids() {
        assert_eq!(id_of("holy-hops"), "holy-hops");
        assert_eq!(id_of("9Holy Relics!"), "holy-relics");
        assert_eq!(id_of("My_Mod__"), "my_mod");
        assert_eq!(camel("holy-hops"), "HolyHops");
        assert_eq!(id_of("x"), "x");
    }
}
