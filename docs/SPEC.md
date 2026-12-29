# MiracleToolChain Specification

> Everything you need, and several things you don't. Specified.

| | |
|---|---|
| Version | 1.20.0 |
| Status | Draft. Describes the implementation at the commit it ships with; where they disagree, one of them has a bug. |
| Covers | the `miracle` command line, `miracle-bake`, the `miracle-toolchain` library, and the parts of MiracleLoader they rely on |

---

## Contents

1. [Scope and conventions](#1-scope-and-conventions)
2. [Components](#2-components)
3. [The project](#3-the-project)
4. [Environment](#4-environment)
5. [Commands](#5-commands)
6. [Baking](#6-baking)
7. [Running](#7-running)
8. [The mod jar and the loader](#8-the-mod-jar-and-the-loader)
9. [The library](#9-the-library)
10. [Templates](#10-templates)
11. [Supported game versions](#11-supported-game-versions)
12. [Versioning and stability](#12-versioning-and-stability)
13. [Known limits](#13-known-limits)
- [Appendix A: exit codes](#appendix-a-exit-codes)
- [Appendix B: names](#appendix-b-names)

---

## 1. Scope and conventions

MiracleToolChain is two things: a command line that creates, builds, checks and runs Minecraft mods for MiracleLoader, and a library mod that covers the common modding cases without the mod naming a game method. This document specifies both: what each command does and leaves behind, what the build produces, and what the library promises.

What it does not specify: RGCT's hook injection and layer merging (see the README, "RGCT" and "Layers"), and Minecraft itself.

**MUST**, **MUST NOT**, **SHOULD** and **MAY** are used as in RFC 2119. "The toolchain" means the `miracle` command line; "the library" means `miracle-toolchain.jar`; "the loader" means MiracleLoader. Game classes are written with their Mojang names (`net.minecraft.server.level.ServerPlayer`), whatever the running version calls them.

Every name comes in two forms: a solemn one and a boring alias. They are equivalent in every respect; Appendix B lists them.

## 2. Components

| artifact | what | depends on |
|---|---|---|
| `miracle-loader.jar` | MiracleLoader: discovery, RGCT, launching | the JDK |
| `miracle.jar` | the command line, with `miracle-bake` built in | the JDK, `miracle-loader.jar` (manifest `Class-Path`) |
| `miracle-bake.jar` | `miracle-bake` alone, for scripts and the build | the JDK |
| `miracle-toolchain.jar` | the library: an ordinary mod (id `miracle-toolchain`) | MiracleLoader ≥ 1.0.0, and the game |
| `opwgb.jar` | OPWGB (since 1.21.0): a library mod (id `opwgb`) with the translator the loader runs on Fabric mods, and what the translations run on (8.19, 8.20) | MiracleLoader ≥ 1.22.0 (OPWGB 1.1.0; 1.0.0: ≥ 1.21.0) |
| `miracle`, `miracle.cmd` | wrappers that run `miracle.jar` next to them (the release zip) or `build/miracle.jar` (a checkout, building it first if it's missing); `miracle.cmd` also checks that the Java is 25 or newer | bash; cmd (Windows) |

All of them MUST run on Java 25 or newer and MUST NOT need anything beyond the JDK: JSON, TOML, HTTP, compilation (`javax.tools`) and bytecode work (`java.lang.classfile`) are the JDK's or our own.

The toolchain finds the loader and the library **next to its own jar** (`miracle-loader.jar`, `miracle-toolchain.jar`), unless told otherwise (section 4.2). The library is needed only by projects that depend on it (section 3.2).

## 3. The project

### 3.1 Layout

A project is a folder with a `miracle.project.toml`. Commands that need a project look for that file in the current folder, then in each parent; the first folder that has it is the project.

```
my-mod/
  miracle.project.toml     what the toolchain reads (3.3)
  miracle.mod.toml         what the loader reads (3.2); copied into the jar as is
  src/                     Java sources, any package layout
  resources/               copied into the jar root (data/, assets/, anything)
  fallback/<version>/src/  fallback functions for one target version (6.4)
  build/                   output: classes/, <id>-<version>.jar         (made by bake)
  run/<side>-<version>/    game folders, one per side and version      (made by pray)
```

`build/` and `run/` are the toolchain's; everything else is the author's, and the toolchain MUST NOT change it, except where a command says so (`genesis` creates it, `bonfire rest` replaces a world).

### 3.2 `miracle.mod.toml`

| key | type | required | meaning |
|---|---|---|---|
| `id` | string | yes | `[a-z][a-z0-9_-]{1,63}`. Unique among loaded mods. `miracle` is reserved for the loader and refused. |
| `name` | string | no | display name; default: the id |
| `version` | string | no | default `0.0.0`. Compared as dotted numbers (8.2) |
| `entrypoint` | string | unless `library` | binary name of a class implementing `io.github.hronosin.miracle.api.MiracleMod` with a public no-arg constructor |
| `library` | boolean | no | `true`: no entrypoint; the mod only brings classes for other mods. It MUST be said explicitly, so a forgotten entrypoint is an error, not a library. |
| `authors` | string array | no | |
| `icon` | string or inline table | no | path of a square PNG inside the jar (from `resources/`), for launchers, mod lists and Modrinth; a leading `/` is ignored. A path the jar doesn't have is reported and dropped. Since 1.47.0 also a table of sizes in pixels to paths, `{ 16 = "icon16.png", 128 = "icon.png" }`: the largest is *the* icon (what `Mods.Mod.icon()` and launchers get); a size that isn't a whole number from 1 to 99999 is refused. |
| `description` (or `gospel`) | string | no | since 1.47.0. What the mod does, in a sentence or two: the log shows its first line (cut at 72 characters), launchers and mod lists all of it. |
| `contributors` (or `apostles`) | string array | no | since 1.47.0. People who helped besides the `authors`, each `"Name"` or `"Name: what they did"` (`"Ann Scribe: the idea"`); a role left empty is none, a name left empty is refused. |
| `license` | string | no | since 1.47.0. Free text; an SPDX id (`"MIT"`, `"LGPL-3.0-or-later"`) is what tools understand. |
| `links` (or `relics`) | inline table | no | since 1.47.0. Name to address: `homepage`, `source`, `issues`, `discord` and `wiki` are the names everyone knows, others are allowed. Each MUST be an `http://` or `https://` address with a host; any other is reported and dropped. |
| `banner` | string | no | since 1.47.0. A wide PNG inside the jar, for cards in mod lists; reported and dropped like a missing icon. |
| `color` | string | no | since 1.47.0. The mod's accent colour, `"#rrggbb"` (stored lower-case); anything else is refused. |
| `depends` | string array | no | `"<id>"` or `"<id> >= <version>"` (spaces optional); since 1.9.0 `"<id>@experimental"` (optionally `>= <version>`) asks for that library's experimental channel. Every entry MUST be satisfied or the game does not start (8.2). |
| `channel` | string | no | since 1.9.0. `"stable"` (the default) or `"experimental"`: which channel of a library this jar is (8.2). Anything else is refused. |
| `communes_since` | string | no | since 1.6.0. The oldest version of this mod that may be on the other side of a connection with this one (9.14). Default: only its own version. A version newer than the mod's own is logged and ignored. |
| `entangles` | string array | no | since 1.1.0. The same form as `depends`, but soft: a mod listed here may be missing. If it's there, in a version that's new enough, it loads first and the two are *entangled* (`Mods.entangled`, 8.5); see 8.2. For optional links to other mods (Event Horizon's `Wormhole`, 9.15). |
| `provides` | string array | no | since 1.49.0. Other ids this mod answers to (one it had before it was renamed, one it stands in for): `depends`, `entangles`, `Mods.get`, `Mods.of` and `Mods.isLoaded` with one of them mean this mod, its version the mod's own. An id that is a real mod's stays that mod's; of two mods providing one id, the first by id has it. |

A key and its other name (`description` and `gospel`, `contributors` and `apostles`, `links` and `relics`) are one key: giving both is refused, naming both. Every refusal names the jar and the key (`card.jar: miracle.mod.toml, color = "gold": ...`) and stops the game, as a broken `miracle.mod.toml` does (8.2); what is reported and dropped is a warning. Launchers don't read this file; 8.47 says what they get.

A mod that uses the library MUST list `"miracle-toolchain"` in `depends` (with or without a version). That is how the toolchain knows to compile against the library and ship it to `run/`, and how the library knows to prepare the mod's hooks (9.3).

### 3.3 `miracle.project.toml`

| key | type | required | meaning |
|---|---|---|---|
| `minecraft` | string | yes | the version the sources are written and compiled against. MUST be unobfuscated (26.1 or newer); an obfuscated one is rejected with a pointer to `targets`. |
| `targets` | string array | no | versions `bake` checks the mod against; default `[minecraft]`. Obfuscated targets get a baked variant (6.3). `minecraft` need not be listed; it is always checked. Entries are versions or patterns (below). |
| `modrinth` | string | no | the Modrinth project (slug or id) `ascend modrinth` publishes to (5.1) |
| `modrinth_loaders` | string array | no | loader tags for Modrinth versions; default `["miracle"]` |
| `modrinth_requires` | string array | no | Modrinth projects (slugs or ids) every version requires |
| `github` | string | no | the repository (`owner/name`) `ascend github` makes releases in |
| `launcher_mirror` (or `reflection`) | boolean | no | since 1.47.0. `false`: `bake` writes no `mcmod.info` (8.47). Default `true`. Both names at once is a heresy. |
| `against` | string array | no | since 1.1.0. Other mods' jars (paths relative to the project) to compile against, for code that talks to mods this one `entangles`: on the class path of `bake` (fallbacks and the baker included) and of `scriptorium`'s projects, never packed into this mod's jar. `pray` copies those that are MiracleLoader mods into `run/<side>-<version>/mods/`. A path that doesn't exist is a heresy. |

**Target patterns.** `"26.*"` means every release whose id starts with `26.`; `">=1.21.11"` every release that compares greater or equal (dotted numbers, 3.4); `"latest"` the latest release. Patterns are expanded against Mojang's version list, releases only, whenever the toolchain needs the targets; so a project picks up new releases by itself. A pattern that matches nothing is a heresy. `bake` prints the expansion.

### 3.4 The TOML subset

Both files, `bake.toml`, and the library's config files use the same flat subset of TOML:

- one `key = value` per line; keys `[A-Za-z0-9_-]+`; a key MUST NOT repeat;
- values: `"strings"` (escapes `\" \\ \n \t`), `["arrays", "of", "strings"]` on one line (a trailing comma is allowed), `true`/`false`, integers (`42`, `-7`, `1_000`), decimals (`1.5`, `2e3`); since 1.47.0, inline tables of strings on one line, `{ key = "value", "a key" = "value" }` (keys bare `[A-Za-z0-9_-]+` or quoted, each once, no trailing comma);
- `#` starts a comment, on its own line or after a value;
- no tables (`[section]`), no multi-line values, no dotted keys, nothing but strings in inline tables.

Anything else is a parse error that names the line.

**Versions** are compared number by number (`1.10` > `1.9`); missing parts count as 0, and anything after `-` or `+` is ignored.

## 4. Environment

### 4.1 The cache

Everything downloaded is cached under `$MIRACLE_HOME`, default `~/.cache/miracle`:

```
minecraft/version_manifest_v2.json      Mojang's version list, refreshed at most hourly
minecraft/versions/<v>/<v>.json         version metadata
minecraft/versions/<v>/client.jar
minecraft/versions/<v>/server-bundle.jar  Mojang's server bundler
minecraft/versions/<v>/server/...       the dedicated server, unpacked from it
minecraft/libraries/<maven path>        libraries, shared between versions
minecraft/assets/indexes, objects       sounds, languages (client runs)
dictionaries/<v>/client.jar             for baking: a copy of the client
dictionaries/<v>/mappings.txt           obfuscated versions only: Mojang's ProGuard mappings
dictionaries/<v>/api.jar                obfuscated versions only: readable stubs for fallbacks (6.4)
```

Rules:

- A file with a known SHA-1 MUST be verified after download and MUST NOT be downloaded again while its hash matches. A failed request is tried up to three times; a hash mismatch fails at once.
- The version list is fetched from `https://piston-meta.mojang.com/mc/game/version_manifest_v2.json`. If that fails and a cached list exists, the cached list is used, however old.
- A version is **obfuscated** if and only if its metadata offers `client_mappings`.
- Mojang's mappings MUST stay in the cache. They are read, never copied into a mod or anywhere else.

### 4.2 Variables and properties

| name | kind | read by | effect |
|---|---|---|---|
| `MIRACLE_HOME` | env | toolchain | cache location (4.1) |
| `MIRACLE_DICTIONARIES` | env | toolchain | dictionaries location; default `$MIRACLE_HOME/dictionaries` |
| `MIRACLE_LOADER_JAR`, `-Dmiracle.loaderJar` | env, property | toolchain | the loader jar, instead of the one next to the toolchain |
| `MIRACLE_TOOLCHAIN_JAR`, `-Dmiracle.toolchainJar` | env, property | toolchain | the library jar, likewise |
| `MIRACLE_IMPATIENT=1`, plainly `MIRACLE_NO_PAUSES=1` | env | toolchain | the rituals (5.4) skip every pause |
| `MODRINTH_TOKEN`; `GITHUB_TOKEN`, `GH_TOKEN` | env | toolchain | `ascend`'s credentials (5.1); never printed |
| `MIRACLE_MODRINTH_API`, `MIRACLE_GITHUB_API` | env | toolchain | where `ascend` sends its requests (default `https://api.modrinth.com/v2`, `https://api.github.com`) |
| `-Dmiracle.showCommand=true` | property | toolchain | `pray` prints the full game command line |
| `MIRACLE_YUKARI=0`, `-Dmiracle.yukari=false`; plainly `MIRACLE_REMARKS=0`, `-Dmiracle.remarks=false` | env, property | toolchain | no remarks from Yukari after errors (7.4) |
| `MIRACLE_EMBROIDERY_JAR`, `-Dmiracle.embroideryJar` | env, property | toolchain | the Embroidery jar `lacuna` compares with, instead of the one next to the toolchain |
| `MIRACLE_WITNESS`, `-Dmiracle.witness`; plainly `MIRACLE_EVENT_LOG`, `-Dmiracle.eventLog` | env, property | Embroidery | the witness: a log line per event fired (`1` for all, or names); the properties first, then the environment |
| `PRISM_DATA` | env | `consecrate`, the build | Prism Launcher's data folder, when it isn't where Prism keeps it by default (5.2) |

Toolchain properties (`-D...`) go to the JVM running `miracle.jar`; through the `miracle` wrapper, pass them in `JDK_JAVA_OPTIONS`, or use the environment variables.
| `JAVA_HOME` | env | the wrappers (`miracle`, `build.sh`, and their `.cmd` twins) | which Java runs the toolchain; `pray` starts the game with the same Java |
| `DISPLAY`, `WAYLAND_DISPLAY` | env | `confess` | whether `pray client` has somewhere to open a window |
| `-Dmiracle.target` | property | loader | the game's real main class (default `net.minecraft.client.main.Main`) |
| `-Dmiracle.modsDir` | property | loader | mods folder (default `mods`) |
| `-Dmiracle.gameClasspath` | property | loader | game jars, instead of the JVM class path |
| `-Dmiracle.dump` | property | loader | folder to write every patched class into |
| `MIRACLE_JAVA`, `-Dmiracle.java` | env, property | `Resurrection` | the Java 25+ to relaunch in: a Java home or a `java` binary (8.8) |
| `-Dmiracle.javaSearch=explicit` | property | `Resurrection` | look only at `miracle.java`/`MIRACLE_JAVA` and `JAVA_HOME` (8.8) |
| `-Dmiracle.showCommand=true` | property | `Resurrection` | print the relaunch command (8.8) |
| `-Dmiracle.temporis.unsafe` | property | loader, `Resurrection` | since 1.8.0: `auto` (default), `on` or `off`: Machina Temporis' stand-in for `sun.misc.Unsafe` (8.11) |
| `-Dmiracle.resurrected` | property | `Resurrection` | set on the relaunched game (to the old Java's version); a relaunch that is still too old stops instead of looping |
| `-Dmiracle.directCalls=false` | property | loader | patch the old way: every patched spot calls the dispatcher with an id, instead of an `invokedynamic` site bound to its hook |
| `-Dmiracle.gameVersion`, `-Dmiracle.obfuscated` | property | loader | override version detection (8.3) |
| `-Dmiracle.configDir` | property | library, templates, loader | config folder (default `config`, relative to the game folder); since 1.45 the loader keeps `miracle/ties.toml` there (8.43) |
| `-Dmiracle.lock` | property | loader | `update` (default), `strict` or `off` (8.7) |
| `-Dmiracle.lockFile` | property | loader | where `miracle.lock` lives (default: next to the mods folder) |
| `-Dmiracle.rawGraphics` | property | loader | since 1.2.0: `warn` (default), `refuse` or `allow`, for mods that call OpenGL or Vulkan directly (8.10) |
| `-Dmiracle.backend` | property | loader | since 1.3.0: `auto` (default: the game's own `options.txt`), `opengl` or `vulkan`: which graphics backend the game is set to use (8.10) |
| `-Dmiracle.cool` | property | loader | since 1.5.1: `false` drops the last word, `Cool :D`, printed on a good ending (no crash banner, no fresh crash report, no stop signal) |

## 5. Commands

```
miracle <command> [arguments]
```

Every command has a solemn name and a boring alias; both MUST behave identically. Options are `--name` or `--name value` and MAY appear anywhere after the command. Unknown commands are refused (`'<x>' is not in the scripture`).

**Errors.** A user error (missing file, bad argument, unknown Minecraft version, wrong setup) is a *heresy*: one line, `HERESY: <what and how to fix it>`, on stderr, exit code 1, no stack trace. A network or disk failure prints `The heavens are silent: <reason>` and exits 1. An interrupted command exits 130. Options a command doesn't know are ignored.

### 5.1 Making mods

#### `genesis <name>` (alias `new`)

```
miracle genesis <name> [--package com.you.mod] [--minecraft <v>] [--ascetic | --template <t>]
miracle genesis --templates
```

Creates `./<name>/` as a new project. It MUST refuse if that folder exists and isn't empty.

- **id**: `<name>` lower-cased, every character outside `[a-z0-9_-]` replaced by `-`, leading non-letters and trailing `-`/`_` dropped, cut to 64 characters. Fewer than two characters left is a heresy. The folder keeps `<name>` as given.
- **class**: the id's `-`/`_`-separated words, capitalized and joined (`holy-hops` → `HolyHops`).
- **package**: `--package`, or `com.example.<id without non-alphanumerics>`.
- **minecraft**: `--minecraft`, or Mojang's latest release if it is unobfuscated, otherwise (or when Mojang can't be reached) `26.2`.
- **targets**: `["<minecraft>", "26.*", "1.21.11"]`.

Files created: `miracle.mod.toml` (version `0.1.0`, `authors` = the OS user name, and `depends = ["miracle-toolchain>=1.0.0"]` unless `--ascetic`), `miracle.project.toml` (with comments, the `ascend` keys commented out), `src/<package>/<Class>.java`, an empty `resources/`, `fallback/README.md`, `.gitignore` (`build/`, `run/` and the IDE files of `scriptorium`) and `README.md`.

The source file is one of:

- the default: a sample that touches each part of the library (a config value, a join greeting, a jump blessing, a `/<id>` command), everything in `onLaunch()`;
- `--ascetic`: plain RGCT, no library, no `depends` (a jump multiplier in `transform()`);
- `--template <t>`: one of the templates in section 10.

`--ascetic` and `--template` together are a heresy, as is an unknown template. `--templates` lists the templates and exits.

#### `bake` (alias `build`)

Compiles the project, adds fallbacks, packs the jar, then checks and bakes it against every target. Section 6 specifies the pipeline. The output is `build/<id>-<version>.jar`. The last line grades the bake (6.7).

#### `pray client|server` (alias `run`)

```
miracle pray client|server [--version <v>] [--username <name>] [--no-build] [--eula] [--jvm <option>]... [-- <game args>]
```

Bakes (unless `--no-build`), then runs the game with the loader and the mod. Each `--jvm` (since 1.8.0) adds one JVM option after the toolchain's own, so it wins: `--jvm --sun-misc-unsafe-memory-access=deny` tries the mod on the Java of tomorrow. A side other than `client` or `server` is a heresy, raised before anything is built. Section 7 specifies the rest.

#### `ascend modrinth|github` (alias `publish`)

```
miracle ascend modrinth [--project <slug>] [-m <text> | --notes <file>] [--type release|beta|alpha] [--no-build] [--dry-run]
miracle ascend github [--repo <owner/name>] [--tag <tag>] [--draft] [-m <text> | --notes <file>] [--type ...] [--no-build] [--dry-run]
```

Bakes (unless `--no-build`; then the jar MUST exist), then publishes `build/<id>-<version>.jar` as a new version.

- **Game versions** are exactly `minecraft` plus the jar's `bake.toml` `checked` and `baked` lists (6.5), newest first: what the bake vouches for, nothing more.
- **Changelog**: `-m`, or the file `--notes` names (relative to the project), or `<name> <version>.`. Both is a heresy.
- **Type**: `--type`, or from the version: `alpha`/`snapshot` in it make an alpha, `beta`/`-rc`/`pre` a beta, anything else a release.
- **`--dry-run`** prints what would be sent and sends nothing; no token is needed.
- **Tokens** come from the environment only and MUST NOT be printed or sent anywhere but their own site: `MODRINTH_TOKEN` (a personal access token that may create versions); `GITHUB_TOKEN`, `GH_TOKEN`, or the output of `gh auth token`.

**Modrinth.** The project comes from `--project` or `modrinth` (3.3), and MUST already exist. Before uploading, the toolchain asks Modrinth for its loader tags; a loader it doesn't list is a heresy that names the loaders it does. (MiracleLoader is not on Modrinth's list as of this version; until it is, `ascend github` is the way.) Game versions Modrinth doesn't list are left out with a note. Then `POST /v2/version` (multipart: `data` JSON with `name` `<name> <version>`, `version_number`, `changelog`, `dependencies` (each of `modrinth_requires`, `required`), `game_versions`, `version_type`, `loaders`, `featured` true, `status` `listed`, `project_id`, `file_parts` `["file"]`, `primary_file` `file`; and the jar as part `file`). Success prints the version's page.

**GitHub.** The repository comes from `--repo` or `github`. `POST /repos/<repo>/releases` with tag `--tag` or `v<version>` (GitHub creates the tag on the default branch if it doesn't exist), name `<name> <version>`, the changelog plus a line naming the checked versions, `prerelease` for anything but a release, `draft` with `--draft`. Then the jar is uploaded as an asset. A release that already exists for the tag is a heresy; so is an upload that fails, with a link to the release to attach it by hand.

`MIRACLE_MODRINTH_API` and `MIRACLE_GITHUB_API` point either at another address (Modrinth's staging server, a test double).

### 5.2 Taking care of things

#### `confess` (alias `doctor`)

Checks the setup and prints one line per check, `[ok]`, `[!!]`, or `[--]` for what doesn't apply (no project here):

1. the Java running the toolchain is 25 or newer, and has a compiler;
2. the loader jar is found; the library jar is found (informational: its absence is only a sin for projects that use it);
3. the cache: location, size, dictionaries present;
4. inside a project: the project, whether it uses the library (and the library is there), `minecraft` is unobfuscated, each target resolves, the last bake;
5. a display to open the client window on.

Then the Aura, the share of checks passed: `100%` "Semblance unlocked.", `≥75%` "Holding.", `≥40%` "Flickering.", less "Broken.". Then each sin again, with its penance. Exit 0 if there are no sins, else 1.

#### `bonfire` (alias `backup`), `grace`

```
miracle bonfire [light] [--anyway]  checkpoint the worlds
miracle bonfire list             list checkpoints, newest first, per run folder
miracle bonfire rest [<name>]    restore one (default: the newest not made by resting)
```

`grace` does the same operations in Elden Ring's words (`SITE OF GRACE DISCOVERED` instead of `BONFIRE LIT`, and so on).

- Works on every `run/<side>-<version>/` that has a world: `world/` for servers, `saves/` for clients (all of its worlds).
- **light** copies each world to `run/<side>-<version>/bonfires/<yyyy-MM-dd_HH-mm-ss>/` (with `-2`, `-3`... if that second is taken), skipping `session.lock`, and prints `BONFIRE LIT`.
- **rest** first moves the current world to `bonfires/<timestamp>_before-rest/`, then copies the chosen checkpoint in its place. It MUST NOT lose a world: the one being left is always kept. Exit 1 if there was nothing to rest at.
- A project with no worlds yet is a heresy.
- Since 1.6.0, a world a running game has open is found by its `session.lock`, which the game keeps locked (a lock another process sees): if the lock can't be taken, the game is running. Then **rest** is a heresy (the game would save over the restored world), and so is **light**, unless `--anyway` (the copy may be torn; after `/save-all` it usually isn't), which says so and lights. A lock that can't be checked (no permission to open it) doesn't stand in the way. `list` doesn't care.

#### `messages` (alias `todo`)

Reads every `.java` file in the project (or the current folder outside a project), except under `build/` and `run/`, and prints each `TODO`, `FIXME`, `HACK` and `XXX` comment as a message on the ground, with its file and line:

| tag | message |
|---|---|
| `TODO` | `Try <text>` |
| `FIXME` | `Be wary of <text>` |
| `HACK` | `Could this be a hack? <text>` |
| `XXX` | `<text> ahead` |

A comment is `//`, `/*`, `*` or `#` followed by the tag; trailing `/*` and `*/` are trimmed; an empty text becomes "something". The "Appraised" count is a hash of the text: stable, and meaningless. Exits 0 (files are read as UTF-8; one that isn't is an I/O failure).

#### `zandatsu [jar]` (alias `inspect`)

Opens a mod jar (default: the project's last bake) without running anything and prints: name, id and version; entrypoint ("spine"); `depends`; class count; the game classes (simple names) it names in `rgct.target(...)` calls with a constant string; the library API it calls (public parts only); whether it brings OSHI hooks (`raw`, `rawBytes`); the versions it has baked variants and fallbacks for; and its `bake.toml`; and (since 1.2.0) what its code reaches for outside the game (8.10), each kind with up to three classes and three of the things named, the notable kinds marked `!`, or `Reaches for: nothing outside the game`. A jar without a readable `miracle.mod.toml` exits 1; a missing jar is a heresy.

#### `exhume <jar|folder>... [--detail] [--minecraft <v> | --game <jar>]` (alias `opwgb`) (since 1.20.0)

Reads Fabric mods' jars without running anything (OPWGB's reader, which the translator will share) and, for each (and each jar nested in `META-INF/jars/`), prints: id, version and file; the Minecraft versions it says it's for; how many mixin classes, and how many of their items translate, translate with a caveat, or not yet; the not-yet reasons, grouped and counted; the loader API classes it names, by who'd provide them (since 1.21.0: OPWGB's own, those its jar has (8.19), else not yet; Fabric API modules: Miracle Embroidery); the other mods it `depends` on; and a verdict: not yet (an item `NOT`, or a class OPWGB doesn't have), translates but needs Miracle Embroidery, or translates and needs only OPWGB (and those mods). Since 1.21.0 it marks as the translator does (8.19): config plugins and implicit overwrites `ok`, `args = "array=get"` the element. Since 1.22.0 (8.20) also access wideners, static `@Shadow`s, `@Inject` at a call (`shift = AFTER` too), `@Local`, `@Share`, old-style local capture, `@ModifyVariable` at the head or a call, `name*` targets, and of several targets some missing `ok`. With several jars, a total and the reasons most wanted first.

- An item is a mixin's injection (`@Inject`, `@Redirect`, `@WrapOperation`, `@WrapWithCondition`, `@ModifyArg`, `@ModifyExpressionValue`, `@ModifyReturnValue` and the rest), member (`@Shadow`, `@Unique`, `@Accessor`, `@Invoker`, `@Overwrite`, plain fields and methods, interfaces it implements, constructors, super calls), or something of the jar (a config plugin, an access widener, intermediary names, a listed mixin that isn't there). Each is `ok` with the RGCT it becomes (`interceptHead`, `wrap(Rgct.harvest(...).encore(1))`...), `ok*` with a caveat, or `NOT` with what's missing.
- `TAIL` (the last return) is `interceptReturn`, with a caveat unless every target method has one return, which only checking against the game can tell.
- Since 1.40.0 it runs the translator too (`Translator.agree`), from `opwgb.jar` beside `miracle.jar` (without it, the reader alone): each problem the translator finds is `NOT` on the item it's about, or a new item, so a verdict of translates means the translator takes the mod. The game it checks against is its client jar with the version's libraries and the JDK, as in the game; `--game` takes a class path (`server.jar:lib.jar`). Stand-ins are OPWGB's and Embroidery's jars beside `miracle.jar`. A nested Fabric API module Embroidery stands in for isn't checked, as the loader leaves it inside.
- With `--minecraft <v>` (its client jar, downloaded if missing) or `--game <jar>`, targets are checked: a target class the game lacks, a target that's an interface, a target method it lacks. An injection whose effective `require` is 0 (its own, else the config's `injectors.defaultRequire`, else 0, as Mixin has it) and whose method is missing is `ok*`: skipped, as Mixin would.
- `--detail` adds every item, by mixin (with its side and targets), the caveats, and the classes of each API group but Fabric API's.
- Since 1.44.0 (8.38) a folder is read one level deep, as a `mods/` folder, and the jars given (and those they nest) are in sight of one another, as the translator has them in the game: a mixin into another mod's class is judged against that class; a target of another mod's (not the game's, not Fabric API's) that none of them has is `ok*`, left out with Mixin's warning, or with Mixin's error that stops the game (8.38), or `ok` for a `@Pseudo` mixin. With other jars in sight, the mods a jar `depends` on are marked `(here)` or `(not here)`.

Exits 0, also when a jar is unreadable or not a Fabric mod (said on its line); no jar is a heresy.

#### `lacuna <jar|folder>... [--detail] [--embroidery <jar>] [--minecraft <version> | --game <jar>]` (alias `gap`) (since 1.39.0)

Reads Fabric mods' jars, and the jars nested in their `META-INF/jars/`, without running anything, and prints what of Fabric API they use that Miracle Embroidery hasn't got. A folder is read one level deep, as a `mods/` folder. A jar with classes under `net/fabricmc/fabric/` is Fabric API's own (Fabric API, its modules, Embroidery) and is skipped; a top-level jar without `fabric.mod.json` isn't a Fabric mod and is skipped. A nested jar with its own `fabric.mod.json` is named `inner (in outer)`; a plain library counts as the mod carrying it. Classes under `META-INF/` (other copies of the jar's classes) are not read.

- What a mod uses: classes named in its constant pool, in `invokedynamic` and `MethodType` descriptors (a callback used only as a lambda), and members referenced, whose owner is under `net/fabricmc/fabric/api/`.
- A class is missing when Embroidery's jar hasn't got it. A member is missing when neither Embroidery's class nor its supertypes declare it, by name and descriptor; supertypes include interfaces (their defaults) and the JDK's classes, read from the running JDK. A chain reaching a class neither Embroidery's nor the JDK's is walked through the game's classes when the game is given (below); without it, it counts as present.
- Injected interfaces (since 1.40.0): a method reference whose owner is neither under `net/fabricmc/` nor the JDK's, with a name and descriptor that an interface Fabric API injects into the owner (or into what it extends) declares, is a use of Fabric API. Fabric API's injections come from the table shipped with the toolchain (`lacuna/injected.txt`, generated from Fabric API's jar: its modules' `transitive-inject-interface` class-tweaker lines and `custom."loom:injected_interfaces"`, each interface's instance methods with its superinterfaces'), and from Fabric API modules named with the mods. It isn't one when the mod's own classes or the game's declare that method. It is missing unless Embroidery injects an interface there (its `META-INF/embroidery/injects.txt`, the interface in its jar) that has the method. It is printed on the game class Fabric API injects into, in the interface's package: `method net.minecraft.world.item.Item.getCreatorNamespace(…) (FabricItem, injected)`.
- The game (since 1.40.0): with `--minecraft <version>` (its client jar, downloaded or cached) or `--game <jar>`, supertypes are walked through the game's classes. That covers injected methods called through a subclass, and a member reached through an Embroidery class's game supertype, with the interfaces Embroidery injects into it. Without the game, the mods' own classes are still walked, a chain reaching a game class counts as present, and a note says so. A class not in the game's jar (a library) counts as present.
- Embroidery's jar: `--embroidery <jar>`, else `-Dmiracle.embroideryJar` or `MIRACLE_EMBROIDERY_JAR`, else the `miracle-embroidery.jar` beside `miracle.jar`.
- Output: per Fabric API package up to its `vN`, the missing classes, then members (`method Owner.name(desc)ret`, `field Owner.name:desc`), each with the mods using it; `--detail` adds the classes of each mod that use it. Then a summary line.

Exits 0 when nothing is missing, 1 when something is, 2 when it couldn't look (no jar, an unknown option, a path that isn't there, a jar that doesn't read).

#### `scriptorium [--idea] [--vscode] [--eclipse]` (alias `ide`)

Inside a project, writes IDE project files; without options, all of them:

- IntelliJ IDEA: `.idea/misc.xml` (JDK 25, language level 25), `.idea/modules.xml`, a module `.idea/<id>.iml` (source folder `src/`, resource folder `resources/`, `build/`, `run/` and `.idea/` excluded) and one module `.idea/fallback-<version>.iml` per `fallback/<version>/` (source folder `src/`, depending on the main module, with that version's readable API (6.4) instead of the primary Minecraft jar); run configurations `Bake`, `Pray (client)` and `Pray (server)` running `miracle.jar` with the project JDK.
- VS Code and Eclipse (`--vscode` and `--eclipse` are the same): `.project`, `.classpath` (`src/`, `resources/`, JavaSE-25, output `build/eclipse`), `.settings/org.eclipse.jdt.core.prefs` (compliance 25), `.vscode/extensions.json` (recommending the Extension Pack for Java) and `.vscode/tasks.json` (`miracle: bake`, the default build task, `miracle: pray client`, `miracle: pray server`). Fallbacks aren't part of this project.

The class path is the one `bake` compiles against (the loader, the library if the mod depends on it, the primary Minecraft version and its libraries), downloading what's missing; `<name>-sources.jar` next to a jar is attached as its sources (the build and the release zip have them for the loader and the library). Paths are absolute, so the files are for one machine: the IDE entries are added to the project's `.gitignore` if missing (`genesis` writes them there from the start). Existing IDE files are overwritten. Exits 0.

#### `consecrate <instance>` (alias `install`)

Installs MiracleLoader into a Prism Launcher instance. Prism's data folder is `--prism <folder>`, else `PRISM_DATA`, else the first of these that has an `instances` folder: on Linux `~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher` (Flatpak), then `$XDG_DATA_HOME/PrismLauncher` (default `~/.local/share/PrismLauncher`); on macOS `~/Library/Application Support/PrismLauncher`; on Windows `%APPDATA%\PrismLauncher`, then `~\scoop\persist\prismlauncher`. None: a heresy listing where it looked.

- The instance is named by its folder, or by the name Prism shows (`name=` in `instance.cfg`), ignoring case; the rest of the arguments, joined by spaces, are the name. None given, or no match: the instances are listed and it's a heresy.
- It MUST refuse while a Prism Launcher process is running (Prism rewrites `mmc-pack.json` on exit), and on an instance with Fabric, Quilt, NeoForge, Forge or LiteLoader.
- Install: `libraries/miracle-loader-<version>.jar` (older `miracle-loader-*.jar` removed), `patches/io.github.hronosin.miracle.json` (a component: `mainClass` `io.github.hronosin.miracle.Resurrection`, the jar as a local library, requiring `net.minecraft`, order 10), the component added to `mmc-pack.json` (backed up to `mmc-pack.json.bak` first; other components kept as they were), and `miracle-toolchain.jar` into the game folder's `mods/` (`.minecraft` or `minecraft`), if the library is next to the toolchain. `--examples` also copies the example mods found next to it (a checkout's `build/`). An obfuscated version gets a note: mods need a variant baked for it. Since 1.8.1, for a version older than 1.21.11 neither the library nor the examples are copied (they can't run there), with a note, and a note if `mods/` already holds `miracle-toolchain.jar`.
- `--uninstall` removes the component, the patch and the loader jar, and leaves `mods/` alone. `--list` lists the instances, marking those with MiracleLoader `[consecrated]`.

`prism-install.sh` and `prism-install.cmd` in a checkout build first, then run `consecrate --examples`.

#### `exorcise [--yes]` (alias `clean`)

Inside a project, lists `build/`, and `logs/`, `crash-reports/` and `debug/` in every `run/` folder, with sizes. With `--yes`, deletes them. It MUST NOT delete worlds, bonfires, configs, sources or anything else. Exits 0.

#### `scribe item|block|entity|fluid|particle|nebula <name>` (alias `assets`)

```
miracle scribe item <name> [--title "Holy Water"] [--force]
miracle scribe block <name> [--title "Altar of Miracles"] [--force]
miracle scribe entity <name> [--title "Heretic"] [--egg zombie | --no-egg] [--model] [--force]
miracle scribe fluid <name> [--title "Holy Water"] [--force]
miracle scribe particle <name> [--force]
miracle scribe nebula <name> [--force]
```

Writes, under the project's `resources/`, what a new item, block or entity needs besides code (9.11). The namespace is the project's id with `-` as `_`:

| kind | files |
|---|---|
| item | `assets/<ns>/items/<name>.json` (model definition), `assets/<ns>/models/item/<name>.json` (`item/generated`), `assets/<ns>/textures/item/<name>.png` |
| block | `assets/<ns>/blockstates/<name>.json`, `assets/<ns>/models/block/<name>.json` (`block/cube_all`), `assets/<ns>/items/<name>.json` (the block's item uses the block model), `assets/<ns>/textures/block/<name>.png`, `data/<ns>/loot_table/blocks/<name>.json` (drops itself unless blown up) |
| entity | `data/<ns>/loot_table/entities/<name>.json` (drops nothing, edit to taste) and a spawn egg `<name>_spawn_egg`: `assets/<ns>/items/<name>_spawn_egg.json` pointing at vanilla's `minecraft:item/<egg>_spawn_egg` with `--egg <egg>`, or at its own `item/generated` model and placeholder texture without; `--no-egg` writes neither the egg nor the loot table (a projectile, say); `--model` also writes `assets/<ns>/geo/<name>.geo.json` (a biped in Bedrock's geometry format: `body`, `head`, `rightArm`, `leftArm`, `rightLeg`, `leftLeg`, laid out like a player skin) and `assets/<ns>/textures/entity/<name>.png` (a 64×64 placeholder in that layout, with a face), for `Being.sculpted()` (9.11) |
| fluid | (since 1.27.0) `assets/<ns>/blockstates/<name>.json` and `assets/<ns>/models/block/<name>.json` (a particle texture only: the fluid's renderer draws it), `assets/<ns>/items/<name>_bucket.json` (vanilla's water bucket model), the names `block.<ns>.<name>` and `item.<ns>.<name>_bucket` (`<Title> Bucket`), and `<ns>:<name>` and `<ns>:flowing_<name>` added to `data/minecraft/tags/fluid/water.json` (`"replace": false`; the ids already there are kept, so several fluids share it): it swims like water. For `Creation.fluid` (9.11) |
| particle | (since 1.8.3) `assets/<ns>/particles/<name>.json` (`{"textures": ["<ns>:<name>"]}`, the game's own format) and `assets/<ns>/textures/particle/<name>.png` (an 8×8 white dot, see-through towards the rim, for Event Horizon's `Hawking.radiation`, 9.15); no names, no loot |
| nebula | (since 1.8.4) `assets/<ns>/particle_effects/<name>.json`, a particle effect in Bedrock's format (identifier `<ns>:<name>`, `particles_blend`, texture `textures/particle/<name>`: motes rising from a disc for two seconds, shrinking, gold to red, fading), and that texture (the 8×8 dot above), for Event Horizon's `Hawking.nebula` (9.15); a Snowstorm export may replace the file as it is |

**Sounds** (since 1.1.0):

```
miracle scribe sound <name> <file> [--music] [--title "Bell tolls"] [--force]
```

Brings a sound file into the mod as `assets/<ns>/sounds/<name>.ogg` and an event `<name>` (with `/` as `.`) in `assets/<ns>/sounds.json`. The game plays Ogg Vorbis only, and plays a sound from a place in the world only if it is mono. So an Ogg Vorbis file that is mono (or any Vorbis for `--music`) MUST be copied unchanged; anything else is converted by `ffmpeg` (`libvorbis`, then its own `vorbis` encoder) or, for wav, flac and aiff, `oggenc`: to mono, or with `--music` to stereo. Without either, it is a heresy that says how to install ffmpeg on each system; nothing is left behind. The kind of an Ogg file is read from its first packet (Vorbis, Opus, FLAC, Speex). `--music` variants are `"stream": true` and get no subtitle unless `--title`; others get `"subtitle": "subtitles.<ns>.<event>"` and that key in `en_us.json` (`--title`, or the name's last part capitalized). The same name again (without `--force`) adds the file as `<name>_2.ogg`, `_3`... and another variant of the event, which the game picks from at random; `--force` replaces the event and its file. Other entries of `sounds.json` are kept.

All kinds add `item.<ns>.<name>`, `block.<ns>.<name>` or `entity.<ns>.<name>` to `assets/<ns>/lang/en_us.json` (entities with an egg also `item.<ns>.<name>_spawn_egg`, "<Name> Spawn Egg"), keeping its other entries; the name is `--title`, or the id's words capitalized. Textures are 16×16 placeholders coloured from a hash of the id (a gem for items and eggs, a framed tile for blocks). Existing files and entries MUST be kept unless `--force`; each file is reported as `wrote` or `kept`. Another kind, or `--egg` on anything but an entity, is a heresy.

#### `dictionary <versions>` (alias `mappings`)

```
miracle dictionary 1.21.11 "26.*" ">=26.2" latest
miracle dictionary --list
```

Fetches the dictionaries for the given versions and patterns (4.1): the client jar (hard-linked to the cached client where the file system allows, copied otherwise) and, for an obfuscated version, Mojang's mappings. Already-fetched files are verified by hash and not downloaded again. `bake` does this by itself for a project's targets; this command is for scripts (the build uses it) and for looking. Without arguments, or with `--list`, it lists the cached dictionaries.

### 5.3 Plumbing

| command | does |
|---|---|
| `classpath <v>` | prints the client jar and the libraries version `<v>` compiles against, separated by the platform's path separator (`:`, or `;` on Windows), on the **last** line of output (download progress may come before it), downloading what's missing. Used by the build. |
| `version` (`--version`) | `MiracleToolChain <version>` |
| `help` (`--help`, `-h`, no command) | the command list |

### 5.4 Rituals

Commands nobody needs, kept on purpose. They MUST NOT change anything outside the terminal. `MIRACLE_IMPATIENT=1` (plainly `MIRACLE_NO_PAUSES=1`) removes their pauses.

| command | does | exit |
|---|---|---|
| `gradle [--really]` | prints a Gradle build (daemon, configuring, remapping, decompiling, progress bars, `BUILD SUCCESSFUL in 5m 3s`) over about 20 seconds, or 5 minutes with `--really`; then admits that nothing was built | 0 |
| `forge` (also `neoforge`, `fabric`, `loom`) | "'forge' is not a miracle command. Did you mean:" `miracle bake`, or `miracle gradle` for those who miss the waiting | 1 |
| `heresy` | finds `import` lines from `net.minecraftforge`, `net.neoforged`, `net.fabricmc`, `org.quiltmc`, `org.spongepowered.asm` and `dev.architectury` in the project's `src/` (or the current folder, outside a project), and assigns one Hail Mary each | 0 if none, else 1 |
| `fast [--seconds N]` | does nothing for N seconds (default 40), counting down | 0 |
| `tithe` | reports the cache size and "offers" a tenth of it; deletes nothing | 0 |

## 6. Baking

### 6.1 Stages

`miracle bake` MUST do the following, in order, and stop at the first failure:

1. Resolve `minecraft`; if it is obfuscated, stop with a heresy.
2. Fetch its client jar and its compile libraries (no natives).
3. Wipe and recreate `build/classes/`.
4. Compile `src/**/*.java` with `--release 25`, UTF-8, all lint except `serial`, `path`, `classfile` and `processing`, annotation processing off. Class path: the loader, the library (if the project depends on it), the libraries, the client.
5. Copy `resources/` and `miracle.mod.toml` into `build/classes/`.
6. Expand the targets (3.3). For each `fallback/<v>/` folder (sorted) whose `<v>` is a target other than `minecraft`, or has a patch release among the targets (`<v>.<n>`, since 1.28; 6.4): compile `fallback/<v>/src` against the loader, the library (if used), **`<v>`'s compile libraries**, the main classes, and **the readable API of `<v>`** (6.4), into `build/classes/META-INF/miracle/fallback/<v>/`. Any other fallback folder is skipped with a line saying why (`fallback/<v> skipped: <v> isn't in targets`, or `... is the version the main sources are written for`); nothing is downloaded for it.
7. Pack `build/classes/` into `build/<id>-<version>.jar`.
8. Fetch each target's dictionary (4.1, `dictionary`), and run `miracle-bake` on the jar, with `minecraft` as a native version and every other target as native or obfuscated, as Mojang says.

A compiler error stops the bake (heresy), as does a `fallback/<v>/` folder without `src/` for a target. A missing reference found in stage 8 does not: see 6.5. (Before 1.6.0, fallbacks compiled against `minecraft`'s libraries, and folders for versions that aren't targets were compiled too.)

### 6.2 Checking

For every target version `miracle-bake` builds a dictionary (the version's class, method and field names, with inheritance), then walks every reference the mod makes to a game class, method or field:

- **native** (unobfuscated) versions: each reference MUST exist in that version, directly or through a superclass or interface.
- **obfuscated** versions: each reference is translated through the mappings, then MUST exist.

RGCT targets are references too: on every version, the target class and method MUST exist. So are limbs (since 1.15.0, 8.12): a field or method named in a `@Limb` MUST exist in the class it names. References into the JDK, the loader and third-party libraries (Brigadier, DataFixerUpper...) are not checked.

**Library mods.** Classes of a library mod given with `--lib` (the toolchain passes the library for projects that use it) are looked *through*: a mod class extending a library class that extends a game class (a `Reliquary` subclass, say) inherits game members through it, and its overrides of game methods are game overrides. Without `--lib`, such references end at the library class and are counted as `into libraries unchecked`, and on obfuscated versions the overrides would keep their readable names and never be called.

### 6.3 Variants

For each target where every reference resolves, `miracle-bake` writes a **variant**, a full copy of the mod's classes, to `META-INF/miracle/baked/<v>/`, when the target is obfuscated, or when it is unobfuscated but has fallbacks (6.4) that change code. An unobfuscated target without fallbacks needs no variant: the main classes run as they are.

In an obfuscated variant, the following are translated through the mappings:

- class names, member names and descriptors, in code, invokedynamic (lambda) sites and method handles;
- method names that override game methods, directly or through a `--lib` library class, and every call to such a method, whoever's class it's called on;
- **RGCT strings**: a string constant directly followed by `Rgct.target(String)` is a class name, and the `method(name[, descriptor])` right after it names a method of that class. Both are translated. A target given without a descriptor is pinned to the exact descriptor of the one method with that name, because obfuscated names are reused across overloads. If the name is overloaded, or the class isn't a string constant, the target is a hole on obfuscated versions ("give the descriptor"). Since 1.6.0, the three string constants right before `Rgct.call(owner, name, descriptor)` or `Rgct.superCall(...)` are a call: the owner is translated as a class, the name as that class's method (declared or inherited) with that descriptor, and the descriptor's classes; a call the version doesn't have is a hole, and one that isn't three constants is a hole on obfuscated versions.

Generic `Signature` attributes and local-variable debug tables are dropped from obfuscated variants. Strings anywhere else (reflection, config) are **not** translated.

Each obfuscated variant also gets `rgct-names.txt`, so the loader's report can print readable names: after a `#` header line, `<obf.class> = <readable.class>` for each target class and `<obf.class>#<obfName><obfDescriptor> = <readableName>` for each target method.

### 6.4 Fallback functions

When a target lacks something the mod uses, the author writes a *fallback*: a partial class with the same name, in `fallback/<v>/src/`, compiled against that version's readable API (for an obfuscated version, `dictionaries/<v>/api.jar`: stubs made from the mappings, with generics and inner classes, method bodies `throw null`). When baking `<v>`, before checking:

- a method **with a body** replaces the main class's method of the same name and descriptor; failing that (since 1.8.6), the main class's methods of the same name and number of parameters whose descriptors name a game class (`net/minecraft/`, `com/mojang/`) this version doesn't have (a type that moved between versions, said in this version's names; noted as `replaced … (its types aren't in this version)`); else it's added;
- a `native` method, or a field, is a declaration only, there so the file compiles; it is dropped;
- constructors, static initializers and `$deserializeLambda$` of the partial class are dropped;
- lambdas in fallback methods get their synthetic methods renamed (`lambda$fallback$<v>$...`, with every non-alphanumeric character of `<v>` replaced by `_`) so they cannot collide with the main class's;
- a replacing method keeps the real method's access flags; a `static` method can't replace an instance one, or the reverse;
- since 1.6.0, a **named nested class** of a partial class is *whole*, not partial: it replaces the main class's nested class of the same name (superclass, interfaces, fields, constructors and methods, all of it), or is added if there is none. That's how a nested class whose very header needs the newer game (`implements` an interface the older one lacks) gets a twin for the older one;
- since 1.6.0, **anonymous and local classes** of a partial class (and whatever is nested in them) are renamed like its lambdas, `Outer$1` to `Outer$fallback$<v>$1`, and added; every reference to them in the fallback's classes, their `InnerClasses`, `EnclosingMethod`, `NestHost` and `NestMembers` follow;
- the merged class's `InnerClasses` and `NestMembers` are the union of the main class's and the fallback's, so the fallback's nested classes are nestmates of the real class (private access works as written);
- since 1.6.0, what **only replaced code used** goes: the main code's lambda bodies, and anonymous and local classes (with what's nested in them), of a nest the fallback touched, that no remaining code of the mod refers to, are dropped from the variant and noted (`dropped <class>`, `dropped <n> lambda bodies in <class>`), so the references they make don't count as holes. `$deserializeLambda$` doesn't keep a lambda: where it would make a dropped one, it throws `IllegalArgumentException`, as it does for any lambda it doesn't know. Named classes are never dropped (reflection can name them); replace them with a whole one instead;
- since 1.49, an **abstract** method of the partial class whose name and descriptor the main class doesn't have replaces its abstract methods of that name and number of parameters whose types this version doesn't have (noted as `replaced … (abstract; its types aren't in this version)`); any other abstract method is a declaration, as before;
- since 1.28, a **top-level class** of the fallback that names a superclass or an interface its main class doesn't have is *whole*, as a named nested class is (noted as `replaced class … (it names a superclass or interface the real one lacks: whole)`): a header can't be patched method by method. A partial class that leaves `extends` and `implements` out, as partial classes do to compile without them, stays partial;
- a class that exists only in the fallback folder is added as is (with its own nested classes).

Since 1.28, a fallback folder covers the version's **patch releases** that have none of their own: `fallback/26.4/` is used for 26.4.1 too (noted as `fallbacks for 26.4 used (no fallback/26.4.1 of its own)`), and is compiled when any target is `26.4` or `26.4.<n>`. A patch release's own folder, when there is one, is used instead, never on top of it.

A broken fallback prints `BAD FALLBACK` with the reason, and that version is neither baked nor checked.

A fallback that covers every hole makes the version bakeable. Fallbacks stay in the jar under `META-INF/miracle/fallback/<v>/`.

### 6.5 Results

For each target `miracle-bake` prints `ok` with the number of references checked (and fallbacks applied), or `MISSING` with the list. It then writes `META-INF/miracle/bake.toml`:

```toml
# Written by miracle-bake. Which game versions this jar is ready for.
baked = ["1.21.11"]                  # versions with a variant (6.3)
checked = ["26.3", "26.2"]           # unobfuscated versions every reference was found in
```

A target with holes is listed in neither. An unobfuscated target with a variant is listed in both. `miracle bake` MUST still produce the jar; the holes are reported, and the loader will refuse (obfuscated) or warn (unobfuscated) on that version (8.3). `miracle-bake --strict` exits 1 instead; the toolchain does not use it.

Jars are rewritten in place. Nothing from the mappings goes into the jar except the readable names in `rgct-names.txt`.

### 6.6 `miracle-bake` directly

```
java -jar miracle-bake.jar [--strict] [--lib LIB.jar]... (--native V=CLIENT_JAR | --obf V=CLIENT_JAR,MAPPINGS_TXT)... MOD.jar...
java -jar miracle-bake.jar --api V=CLIENT_JAR,MAPPINGS_TXT OUT.jar
```

Usage errors exit 2.

### 6.7 Style

The last line of `bake` grades it by wall time, Devil May Cry style:

| time | rank |
|---|---|
| < 2.5 s | `SSS  Smokin' Sexy Style!!  Jackpot!` |
| < 4 s | `SS   Sick Skills!` |
| < 7 s | `S    Savage!` |
| < 12 s | `A    Apocalyptic!` |
| < 20 s | `B    Badass!` |
| < 40 s | `C    Crazy!` |
| otherwise | `D    Dismal.` (first bakes download Minecraft) |

The rank has no other effect.

## 7. Running

### 7.1 Common

`pray` bakes (unless `--no-build`; then the jar MUST already exist), resolves the version (`--version`, default `minecraft`; a version outside `targets` gets a note, not an error), and prepares `run/<side>-<version>/`:

- `mods/` gets the project jar, after this mod's earlier builds are deleted: files named `<id>-<version>.jar` whose version starts with a digit (so a mod `holy` leaves `holy-hops-1.0.jar` alone);
- if the project depends on the library, `mods/miracle-toolchain.jar` is refreshed; otherwise it is removed.

Other jars in `mods/` are left alone: dropping more mods there is how to test combinations.

The game is started with the Java running the toolchain, in `run/<side>-<version>/`, with the loader first on the class path and `io.github.hronosin.miracle.MiracleMain` as the main class. Anything after `--` is appended to the game's arguments.

### 7.2 Server

- The EULA: `--eula` writes `eula.txt` with `eula=true`. Without it, and without an accepted `eula.txt` already there, `pray server` explains and exits 1. The toolchain MUST NOT accept Mojang's EULA on the user's behalf in any other way.
- On the first run, `server.properties` is written once: `server-ip=127.0.0.1`, `online-mode=false`, `white-list=false` (since 1.8.5: 26.3's own default is a whitelist, which turned `pray client` away), `spawn-protection=0`, and a motd. The author's later edits are kept.
- JVM: `-Xmx2G --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow --add-opens=java.base/java.nio=ALL-UNNAMED`, the `--jvm` options, `-Dmiracle.target=net.minecraft.server.Main`; game argument `nogui`. The class path is the loader, the server jar and the libraries from Mojang's server bundler.

### 7.3 Client

- Libraries, natives for this OS and architecture, and assets are fetched as the version's metadata describes, honouring its OS rules.
- The player is **offline**: name from `--username` (default `Pilgrim`), UUID derived the way vanilla does for offline players (`OfflinePlayer:<name>`), access token `0`, user type `legacy`. No Microsoft account is involved.
- JVM and game arguments come from the version's metadata with its `${...}` variables substituted; the toolchain adds `-Xms1G -Xmx4G`, `-Dmiracle.target=<the version's main class>`, `--enable-native-access=ALL-UNNAMED` and `-cp` if the metadata lacks them, `--add-opens=java.base/java.nio=ALL-UNNAMED` (8.11), and the `--jvm` options. Native libraries are used as jars on the class path.

### 7.4 Endings

After the game exits:

- exit code 0, no crash report written during the run and no fatal cause seen (below): `Amen.`, exit 0;
- otherwise: `YOU DIED`, the game's exit code, and the newest crash report written during the run (from `crash-reports/`, by modification time). `pray` exits with the game's code, or 1 if the game exited 0 after crashing (a dedicated server does, and so does a client that found no graphics).

The game's output passes through byte for byte, stdin included (a server's console works), while `pray` watches it for a few known causes of death and, if one shows up, explains it after `YOU DIED` as `What killed it: ...`:

| cause | seen as | fatal with exit 0 |
|---|---|---|
| no graphics | `No context is current`, `No supported graphics backend was found`, WGL and GL context failures | yes |
| no display | `Unable to initialize SDL: No available video device`, `No X11 DISPLAY variable was set`, `The DISPLAY environment variable is missing` (GLFW, before 26.3) | yes |
| port taken | `FAILED TO BIND TO PORT`, `Address already in use` | no |
| out of memory | `java.lang.OutOfMemoryError` | no |

**Yukari.** After a heresy, a file system error or a death, Yukari Yakumo remarks on it from a gap, on a line of its own starting with `  Yukari, from a gap:`. The remark comes after the plain explanation, never instead of it, and depends only on the error (the same error, the same remark). `MIRACLE_YUKARI=0` or `-Dmiracle.yukari=false` (plainly `MIRACLE_REMARKS=0`, `-Dmiracle.remarks=false`) silences her.

## 8. The mod jar and the loader

The toolchain's output is only useful if the loader takes it. This section fixes that contract.

### 8.1 Jar layout

```
miracle.mod.toml                          (3.2) MUST be at the root
<classes and resources>                   the mod, in readable (unobfuscated) names
META-INF/miracle/bake.toml                (6.5) absent if never baked
META-INF/miracle/baked/<v>/...            translated classes for obfuscated version <v>
META-INF/miracle/baked/<v>/rgct-names.txt
META-INF/miracle/fallback/<v>/...         fallback classes, as compiled
```

A jar without `miracle.mod.toml` is skipped with a warning.

### 8.2 Discovery and order

1. Every `*.jar` directly in the mods folder is read (a missing mods folder is created empty), and, since 1.21.0, the translations of the Fabric mods among them (8.19). Two jars with the same id stop the game, as do a broken `miracle.mod.toml` or `bake.toml`, a bad id, a missing entrypoint without `library = true`, and a malformed `depends` entry.
2. Every `depends` entry is checked: the mod MUST be present, and at least the stated version; a mod MUST NOT depend on itself. `miracle` is the loader's own version. All problems are listed together, then the game stops.
3. Load order: dependencies before the mods that need them; otherwise alphabetical by id. A dependency cycle stops the game and names the circle.
4. Channels (since 1.9.0): the two channels of a library share its id, and only one MAY be present; both stop the game, saying to keep one. The experimental channel MUST have everything the stable channel of the same major version has (mods made for the stable one run on it), plus what isn't stable yet. A `depends` entry with `@experimental` MUST find the experimental channel; with the stable one present, the game stops, naming `<id>-experimental-*.jar`. An `entangles` entry with `@experimental` and the stable one present is a warning and no entanglement. The mod list in the log marks the experimental channel (`(<id> <version>, experimental)`) and says once that it's experimental. `@experimental` with `miracle` is refused.
5. `entangles` (since 1.1.0): an entry naming a mod that isn't there is ignored; one whose version is too old is a warning, and no entanglement. Otherwise the other mod loads first, unless it already needs this one (through `depends` or earlier entanglements, directly or through others): then that entanglement is dropped with a warning, because someone has to go first. Entanglements are added mod by mod, in id order, each only if it closes no circle. A mod entangling itself, or `miracle`, stops the game. The mod list in the log says `entangled with ...`.

### 8.3 Choosing a variant

The loader reads the game version from `version.json` in the game jar (`-Dmiracle.gameVersion` overrides), and considers the game obfuscated if it has a `version.json` but no `net/minecraft/world/entity/LivingEntity.class` (`-Dmiracle.obfuscated` overrides). Then, per mod:

| the mod... | the game is obfuscated | the game is not |
|---|---|---|
| was baked for this version | its variant goes in front of its own classes; `rgct-names.txt` feeds the report | its variant (fallbacks merged in) goes in front of its own classes |
| was baked, not for this version | the game stops: the mod needs a variant for exactly this version | a warning if the version isn't in `checked` (and is known) |
| was never baked | a warning: names it uses won't be found | loads as is |

Since 1.8.1, the game stops once for all the mods without a variant, naming each, and the advice fits the mod: MiracleToolChain runs on 1.21.11 and 26.x only, so a mod for an older version does without it; a mod whose baked and checked versions are all newer than the game (compared as release numbers) was made for newer versions only; any other needs a variant baked for exactly this version.

### 8.4 Lifecycle

1. Discover, check dependencies, order (8.2), pick variants (8.3). Publish the mod list through the `Mods` API. The log lists the mods, one line each: `<name> (<id> <version>)`, then `, a library`, `, entangled with ...`, `, by <authors>` where they apply, and `: <description>`'s first line, cut at 72 characters at a word with `...`; since 1.47.0 a mod with `contributors` gets a second line, `      with <name> (<role>), ...`.
2. Create each mod's entrypoint (libraries have none) and call `transform(Rgct)` on each, in load order. Game classes MUST NOT be loaded here: any class loaded now can no longer be patched, and if a mod targets one, the game stops and names it.
3. Freeze RGCT. Print the report (who patches what, with what effects) and warnings about possible conflicts and missing target classes. Compare with `miracle.lock` (8.7). `Mods.launched()` becomes true.
4. Call `onLaunch()` on each mod, in load order.
5. Run the game's `main`. Classes are patched as they load.

### 8.5 `io.github.hronosin.miracle.api.Mods`

Available from phase 2 on.

| member | returns |
|---|---|
| `all()` | every mod, in load order: `Mod(id, name, version, authors, jar, library, depends, icon, description, contributors, license, links, icons, banner, color)`; `iconBytes()` reads the icon from the jar. The constructor of the first eight (before 1.47.0) remains, the rest empty or null. |
| `Mod.description()`, `contributors()`, `license()`, `links()`, `icons()`, `banner()`, `color()` | since 1.47.0: what the mod's card says (3.2): the description (`""` if none); `Contributor(name, role)` each, `role` null if none; the license or null; the links that are http(s), in their order; the icon table, size to path, smallest first (empty when `icon` was one path); the banner's path or null; `"#rrggbb"` or null |
| `Mod.icon(size)`, `iconBytes(size)`, `bannerBytes()` | since 1.47.0: the icon to show `size` pixels wide: the smallest in the table at least that big, else the largest; `icon()` without a table. Its bytes; the banner's bytes. Null if there's none |
| `get(id)`, `of(id)`, `isLoaded(id)` | one mod (`of` throws if absent) |
| `game()` | `Game(version, obfuscated, client)`; `client` is false on a dedicated server |
| `launched()` | true from phase 3 on |
| `owner(Class)` | the mod whose jar (baked variants included) a class came from, or empty |
| `graphicsBackend()` | since 1.3.0: the graphics backend the game is set to use, known before it starts: `"opengl"`, `"vulkan"`, `"default"` (the game picks when it starts) or `"none"` (a server) (8.10) |
| `Mod.experimental()` | since 1.9.0: whether it's a library's experimental channel (8.2) |
| `gameplay()` | since 1.11.0: the mods that change how the game plays (8.13), id to `Class#method`; known from `onLaunch()` on |
| `entangled(id)` | since 1.1.0: the mods `id` is entangled with (8.2), in its `entangles` order; empty for a mod with none, or one that isn't there |

### 8.6 Patching on behalf of dependents

`rgct.onBehalfOf(id)` returns an `Rgct` view whose patches are registered in the name of mod `id`, so the report, the conflict checks and crash blame name that mod. It MUST only be allowed when mod `id` lists the caller's mod in its `depends`, and only before the freeze.

### 8.7 `miracle.lock`

After the freeze the loader writes down what every mod patches, one line per patch, and keeps it in `miracle.lock` next to the mods folder (`-Dmiracle.lockFile` elsewhere):

```
game 26.3 server
mod hallelujah 1.0.0
  net.minecraft.world.entity.LivingEntity#getJumpPower()F intercept@RETURN [modifies return]
  net.minecraft.server.MinecraftServer#tickServer(Ljava/util/function/BooleanSupplier;)V @RETURN [observes]
mod miracle-toolchain 1.3.0
  ...
```

- A line is `<class>#<method><descriptor> <where> [<effects>, priority n]`, effects as in the report (`observes`, `reads only`, `modifies return`, `sets args`, `cancels`, `cancels with a value`...); `<class> raw [whole class]` and `<class> rawBytes [whole class]` for raw patches; `<class> graft [<interface>: <n> field(s)]` for grafts (since 1.12.0); `<class>#<method><descriptor> wrap [<call>]`, `modifyArg <n> [<call>]` and `modifyResult [<call>]` for wraps (since 1.14.0, 8.15); `<where>` is `@HEAD`, `@RETURN`, `intercept@HEAD`, `intercept@RETURN`, or (since 1.13.0, 8.14) `@CALL`, `@AFTER_CALL` or `intercept@CALL` followed by the call (`<owner>.<name><descriptor>`, binary names) and, for one call of several, ` #<n>`; the same hook twice reads `x2`. On an obfuscated game, names come from the baked variants' `rgct-names.txt` where available. Lines are sorted, mods by id: the file diffs well in version control.
- Patches made through `onBehalfOf` (8.6) count for the dependent mod: a library's patches are listed under the mod that asked for them.
- Each start compares. No lock yet: pin it. A lock pinned on another game (version or side): pin afresh, saying so. Same patches: say so; if only versions changed, rewrite quietly. Different patches: print, per mod, `<id> <old> -> <new>` (or `(new)`, `(gone)`, `(same version, different patches: a setting?)`) and the `+`/`-` lines.
- `-Dmiracle.lock`: `update` (default) prints the difference and pins the new state; `strict` prints it and stops the game without touching the file (delete it, or start once with `update`, to accept); `off` does nothing. Another value stops the game.
- An unreadable lock is reported and replaced.

### 8.8 Resurrection

MiracleLoader needs Java 25 (the ClassFile API); its bytecode can't be downgraded. A launcher starts each game version with the Java that version asks for (21 for 1.21.11), so the loader jar has a second main class, `io.github.hronosin.miracle.Resurrection`, compiled for Java 8. Launchers SHOULD use it (`consecrate` does); `MiracleMain` stays for launchers that already run Java 25.

- On Java 25 or newer it calls `MiracleMain.main` in the same process.
- On an older Java it prints which Java it was started with (and, from the class path, which version the game asks for), looks for Java installations, and picks the newest that is 25 or newer. Where it looks, in order: `-Dmiracle.java` or `MIRACLE_JAVA`; `JAVA_HOME`; then, unless `-Dmiracle.javaSearch=explicit`, every `java` on the `PATH` and the usual places (system JVM folders, SDKMAN, `~/.jdks`, Prism Launcher's and the official launcher's runtimes, Adoptium, Zulu and Microsoft on Windows, macOS's `JavaVirtualMachines`). A Java's version comes from its `release` file, or from asking it.
- It then starts `<java> -XX:+IgnoreUnrecognizedVMOptions <its own JVM options> <Machina Temporis' flags> -Dmiracle.resurrected=<old version> -cp <its class path> io.github.hronosin.miracle.MiracleMain <arguments>`, with the same standard streams, and exits with the game's exit code. Stopping it stops the game. Machina Temporis' flags (since 1.8.0) are `--enable-native-access=ALL-UNNAMED` unless some `--enable-native-access` is there already, and `--add-opens=java.base/java.nio=ALL-UNNAMED` unless it is.
- Since 1.8.0, on Java 25 or newer, it relaunches in the same Java (same command, `-Dmiracle.resurrected` set) when Machina Temporis would need its flags and they are missing: Unsafe's memory access is denied (`sun.misc.unsafe.memory.access` is `deny`, or `-Dmiracle.temporis.unsafe=on`) or the JVM options hold `--illegal-native-access=deny`. Otherwise it hands over in the same process, as before.
- With no Java 25 or newer, it prints `No Java 25 or newer was found, so there is no miracle today.`, what it found, and how to fix it, and exits with 1.

### 8.9 The Java agent

`miracle-loader.jar`'s manifest names `Premain-Class: io.github.hronosin.miracle.Agent` (compiled for Java 8), so the loader also runs as `-javaagent:miracle-loader.jar[=<mods folder>]` with the game's own main class:

- On a Java older than 25 it prints which Java it got and where to change it, and exits with 1.
- Otherwise, before the game's `main`: mods are found (in the folder after `=`, else `miracle.modsDir`, else `mods`), resolved, and appended to the system class path; a mod's baked variant (8.3) is copied into a temporary jar appended before the mod's own, whose classes still count as the mod's (`Mods.owner`). Then the same steps as 8.4: `transform()`, freeze, report, lint, `miracle.lock`, the too-early check, and `onLaunch()`. A class-file transformer applies RGCT to every class loaded afterwards outside the JDK; if patching fails, the game stops with the crash banner instead of loading the class unpatched.
- An exception escaping the game's main thread gets the same crash banner and blame as under `MiracleMain`, and exit code 1.
- `miracle.target` and `miracle.gameClasspath` don't apply; everything else in 4.2 does.
- Both at once (since 1.4.1): if the agent has run, `MiracleMain` (and so `Resurrection`) only says so and calls the game's main (`miracle.target`) from the class path, which the agent already patches. The mods are loaded once.

### 8.10 Reach (since 1.2.0)

Right after the mod list, the loader reads every mod jar's classes (and fallbacks) without loading them, and notes what their constant pools name outside the game:

| kind | what counts | notable |
|---|---|---|
| starts processes | `ProcessBuilder`, `Runtime.exec` | yes |
| loads native code | `System`/`Runtime` `load`/`loadLibrary`, `java.lang.foreign.Linker`/`SymbolLookup` | yes |
| uses the network | `Socket`, `ServerSocket`, `DatagramSocket`, `URLConnection`, `HttpURLConnection`, `java.net.http.*`, socket and datagram channels, `URL.openConnection`/`openStream` | yes |
| makes classes from bytes | `ClassLoader.defineClass`, `Lookup.defineClass`/`defineHiddenClass`, `URLClassLoader` | yes |
| uses Unsafe | `sun.misc.Unsafe`, `jdk.internal.misc.Unsafe` | yes |
| calls OpenGL or Vulkan directly | anything in `org.lwjgl.opengl`, `org.lwjgl.opengles`, `org.lwjgl.vulkan`, named from outside `org.lwjgl` | yes |
| can end the game itself | `System.exit`, `Runtime.exit`/`halt` | yes |
| writes, moves or deletes files | `Files` writing, moving, copying, deleting and creating methods, `FileOutputStream`, `FileWriter`, `RandomAccessFile`, `File.delete`/`renameTo`/`mkdirs`... | no |
| opens private members | `setAccessible`, `trySetAccessible`, `MethodHandles.privateLookupIn` | no |

A mod that names notable kinds gets one line: `Reach: <id> starts processes, uses the network. (miracle zandatsu shows where.)`. This is a label, not a verdict and not a sandbox (Java 25 has none): it sees what the code names, not what it does; reflection can hide more, and naming isn't misusing.

**The backend** (since 1.3.0). On clients, before the mods' code runs, the loader works out which graphics backend the game is set to use and logs it (`Graphics: Vulkan (options.txt)`): `-Dmiracle.backend=opengl|vulkan` if the player says so; otherwise (`auto`, the default) `preferredGraphicsBackend` in `options.txt` in the game folder (`--gameDir`, else the working folder): `"opengl"`, `"vulkan"` or `"default"`, which is also what a missing file or setting means. Versions before 26.2 have OpenGL only, whatever is set. Servers: `none`. Another `-Dmiracle.backend` value stops the game. `Mods.graphicsBackend()` returns it; what the game ends up running is Event Horizon's `Lensing.backend()` (9.15).

**Raw graphics.** A mod that calls OpenGL or Vulkan past the game's own API (blaze3d, renderpearl) breaks other mods' rendering, and doesn't work on the other backend. `-Dmiracle.rawGraphics`: `warn` (default) logs, per mod, the first such call and where, and what that means for the backend the game is set to (can work here; won't work here; won't if the game picks the other); `refuse` stops the game listing every such mod; `allow` says nothing (the kind still shows in the `Reach` line). Another value stops the game. Servers draw nothing, so the rule doesn't apply there. `bake` warns the author about the same, after baking.

### 8.11 Machina Temporis (since 1.8.0)

**Macros.** `Rgct.everywhere(String... packages)` returns a target whose `redirect`/`redirectVoid` take the same shapes as a method's (8.4's redirects, `Rgct.call` included), plus `redirect(Call, MethodHandle)` for code RGCT never loads. A macro replaces the call in every method with a body of every class whose binary name starts with one of `packages`:

- `packages` MUST be non-empty, each non-blank; a prefix of, or under, `java.`, `javax.`, `jdk.`, `sun.`, `com.sun.` or `io.github.hronosin.miracle.` is refused (`IllegalArgumentException`).
- Only a call whose instruction names exactly the macro's class, name and descriptor matches (no subclasses). A class whose constant pool names no macro's call is returned untouched.
- The top-level class the replacement is written in, and its nested classes, are left alone.
- A class's own redirects are tried before macros, so a method's redirect wins.
- Two macros of the same call (8.4's sameness) in packages where one is a prefix of the other: `RgctConflictException` naming both mods.
- A class file older than Java 7 (major version 51) is left alone, with a warning, when a macro would have applied.
- The startup report lists macros, one line per mod and packages (dozens of calls on one class become `N calls on <class>`); the first class a mod's macros rewrite is logged, once per mod. `miracle.lock` pins a mod's macros like its other patches. No warning is given for a class in the packages that never makes the call.

**The loader's anachronisms**, installed before any mod's `transform()`, under the id `machina-temporis`:

- **Unsafe.** When `-Dmiracle.temporis.unsafe` is `on`, or `auto` (the default) and `sun.misc.unsafe.memory.access` is `deny`: macros over `org.lwjgl.` for `sun.misc.Unsafe`'s `get`/`put` of every primitive (address and object forms), `getBoolean`/`putBoolean`, `getObject`/`putObject`, `getAddress`/`putAddress`, both `copyMemory`, both `setMemory`, `objectFieldOffset` and `arrayBaseOffset`, written with `java.lang.foreign`. A `null` base is an address; a primitive array is the array, offsets counted from Unsafe's `ARRAY_*_BASE_OFFSET`; any other object is its fields, in a layout made per class (superclass fields first, then the class's own instance fields in declaration order, each aligned to its size, from offset 16; references take `ARRAY_OBJECT_INDEX_SCALE`). In that layout a read where no field is reads 0, a read past the last field reads a value of the object's own, and a write to either writes nothing; a reference read as a number reads its identity hash. `io.netty.noUnsafe` is set to `true` unless already set. Needs `--enable-native-access=ALL-UNNAMED` and `--add-opens=java.base/java.nio=ALL-UNNAMED`; without them the loader stops before the game starts, naming them. `off`: never; another value stops the game.

**Apocrypha** (since 1.8.7). A library mod may define classes in a package no module of the running JDK has (`javax.xml.bind`, `javax.jws`, `org.omg.CORBA`...), so an API Java removed comes back in its old package. Classes under `java.`, `javax.`, `jdk.`, `sun.` and `com.sun.` are asked of the JDK first; only when it has none does the mods' class path define them, without RGCT (as everything under those prefixes). Under `java.` nothing can be defined (the JVM's own rule). A missing dependency whose id starts with `apocrypha-` is named as a book of Apocrypha in the startup report. The example, `apocrypha-bind` 0.1.0, is `javax.xml.bind.DatatypeConverter` without `parseQName`, `printQName` and `setDatatypeConverter`: base64 printed without line breaks and parsed leniently (characters outside the alphabet skipped), hex printed upper case and parsed in either case (odd length: `IllegalArgumentException`), numbers trimmed (`+` allowed for integer and decimal), `INF`/`-INF`/`NaN` for floats and doubles, `true` and `1` true for booleans, dates through `javax.xml.datatype`.

### 8.12 Grafts (since 1.12.0)

`ClassTarget.graft(Class<?> iface)` makes the target class implement `iface`, a public interface of the mod's, read from its class file (no reflection, so the game types it names aren't loaded):

- Every abstract method MUST be named `<prefix><something>`, the prefix being the mod's id with `-` and `.` as `_`, then `$` (`jump-counter`: `jump_counter$`), and MUST be a getter (no parameters, not `void`) or a setter (one parameter, `void`). A getter and a setter of one name MUST have one type. Each name becomes a private synthetic field of the target class, named like the methods, of that type, starting at its default value; the getter returns it, the setter sets it. Default methods are left to Java; static and private ones are the interface's own. `iface` MUST NOT extend other interfaces.
- Refused at registration with an `IllegalArgumentException` saying why: anything above broken, a class that isn't a public interface, the same interface twice on one class, and one name in two grafts of one mod. Refused when the class loads: a target that is an interface, and a target that already declares one of the accessors. Warned about: a default method the target declares too (the target's wins).
- The report lists `<graft>  graft  <- <mod>  [+ <Interface>: <name> <type>, ...]`, names without the prefix. Grafts don't count for 8.13.

**Limbs** (since 1.15.0). An abstract method of a graft annotated `@io.github.hronosin.miracle.rgct.Limb` (runtime retention) makes no field: `field = "<class>#<name>"` or `method = "<class>#<name>"`, exactly one of them, `<class>` the binary name of the graft's target (refused at registration otherwise: anything but one `#` with text on both sides, both or neither element set, another class). Prefix rules as above.

- A field limb is a getter or a setter; a getter and a setter of one name MUST name the same field (and both be limbs). They read and write the target's field of that name whose descriptor is the accessor's type (`getstatic`/`putstatic` for a static one).
- A method limb calls the target's method of that name and the limb's own descriptor, with the limb's arguments: `invokestatic` for a static one, `invokespecial` for a private one, `invokevirtual` otherwise.
- The member MUST be declared by the target itself. When the target class is transformed, a limb whose member isn't there (or a field of another type, or a setter of a `final` field) is a dead limb: warned about (`RGCT: <mod>'s limb <Interface>.<name> reaches for <class>#<member>, but <why>. A dead limb: it throws if pulled.`), and its body throws `NoSuchFieldError` or `NoSuchMethodError` with the same reason.
- `miracle-bake` treats each limb as a reference to its member (6.2): checked on every version, translated on obfuscated ones (the class and member names in the annotation; the descriptor from the limb's own, translated).
- The report lists field limbs as `limb <member> <type>` and method limbs as `limb <member><descriptor>` among the graft's fields; `miracle.lock` as `<class> graft [<interface>: <n> field(s), <m> limb(s)]` (`, <m> limb(s)` only when there are any).

### 8.13 Gameplay (since 1.11.0)

After the freeze, the loader works out which mods change how the game plays, not only how it looks, from `miracle.lock`'s lines (8.7): a mod is listed when one of its patches is on a class under `net.minecraft.world.` (the game's own rules, which a client also runs for its own player) and does more than observe or read (`[observes]` and `[reads only]` don't count; changing effects, effects unknown, redirects, wraps (since 1.14.0) and whole-class patches do). The first-party libraries' own patches (`miracle-toolchain`, `event-horizon`) are machinery and don't count; what they patch on behalf of a mod is that mod's (8.6). `Mods.gameplay()` returns mod id to `Class#method` (simple class names, in order, without repeats). On a client with any, the log says `Gameplay: <mod> (<Class#method>, ...), ... change(s) how the game plays, not only how it looks. On a server without them, that's cheating in its eyes: anti-cheats may kick or ban, and many servers' rules forbid it.`

It's a label read from the code, not a verdict: a mod that changes a rule only the server runs (spawning) is listed too, and one that hides what it does isn't. The library asks the player before Multiplayer (9.14).

### 8.14 Hooks at a call (since 1.13.0)

`MethodTarget.atCall(Call, Hook)`, `afterCall(Call, Hook)` and `interceptCall(Call, ContextHook)` hook the target method at each instruction that makes `call`; each has a form with an `int nth` after the call, for the `nth` such instruction only, counted from 0 in the order of the method's code. `call` is made by `Rgct.call`: a method reference of a shape `Redirect.Call0`..`Call9` (returns a value) or `Redirect.Do0`..`Do9` (returns nothing), or `(owner, name, descriptor)` strings, translated like a target's; it matches as a redirect's does (a call naming a subclass, subinterface or implementing class of the owner matches). A `new` is refused at registration (redirect it instead); `super(...)` and `this(...)` in a constructor never match. A `super` call (`Rgct.superCall`) does.

- `atCall`: the hook runs right before the call, after its arguments are evaluated; `afterCall`: right after it returns (not when it throws). Both observe: `self` (null in a constructor and a static method).
- `interceptCall`: as `interceptHead` (the same `HookContext`, priorities and merging between mods, 8.4's rules), run right before the call. Argument changes are stored into the method's parameters, so they count from there on, not for the call itself. Cancelling returns from the method at that point, with the value asked for if it returns one.
- At one instruction, `atCall` hooks run first, then the merged intercept; `afterCall` hooks after the call. Mods' hooks run in load order.
- A method that makes the call fewer than `nth + 1` times (or never) gets a warning at the freeze: `hooks <class>#<method> <where>, but that method never makes that call [that many times]`. The report lists `<where>  <- <mod>  [<effects>]` with `<where>` as in 8.7.

### 8.15 Wraps (since 1.14.0)

`MethodTarget.wrap(call, wrapper)`, `wrapVoid(call, wrapper)`, `modifyArg(Call call, int n, Redirect.Modify<T> change)` and `modifyResult(Call call, Redirect.Modify<T> change)` put a layer around every instruction of the target method that makes `call` (matched as a redirect's, 8.14; a `new` and `super(...)`/`this(...)` are never wrapped, and a `new` is refused at registration).

- `wrap` takes a call of shape `Redirect.CallN` (a method reference, or `Rgct.call`/`Rgct.superCall` with any `Redirect.WrapCallN`) and a `Redirect.WrapCallN` wrapper: the call's `N` values (receiver first for an instance call), then `original`, a `Redirect.CallN` that runs the rest of the layers and the call. `wrapVoid` is the same with `DoN` and `WrapDoN`. The wrapper returns what the call site gets; it MAY call `original` any number of times, with any values. Refused at registration: `wrap` of a call that returns `void`, `wrapVoid` of one that doesn't. When the call is first made, a wrapper whose last parameter isn't `Redirect.CallN`/`DoN` of the call's `N`, or whose types don't fit the call site, stops the game naming both.
- `modifyArg`: `change` gets argument `n` (from 0, receiver excluded) and returns its replacement; `modifyResult`: gets what the call returned and returns the replacement. Refused at registration: an `n` the call's descriptor doesn't have, `modifyResult` of a `void` call. A `change` that doesn't take and return the value's type stops the game the first time the call is made.
- Layers: all of one instruction's wraps, of every mod, in load order (registration order within a mod), the first outermost: it gets the arguments first and the result last; `modifyArg` filters arguments on the way in, `modifyResult` the result on the way out. The innermost layer calls the instruction's own method (as a constant method handle of the same kind: static, virtual, interface or special), or a redirect's replacement (8.4) when one replaces the call there. `atCall`/`afterCall`/`interceptCall` hooks at the same instruction run outside all layers.
- The call site is an `invokedynamic` bound once; `original` is an object whose handle is a constant to the JIT. Primitive values are boxed on their way to and from a wrapper.
- A wrap in a method that makes the call nowhere gets a warning at class load: `mod '<id>' has a <wrap|modifyArg n|modifyResult> of <call> in <class>#<method>, but that method never makes that call`. The report lists `<method>  <wrap|modifyArg n|modifyResult>  <- <mod>  [<call>]`.

### 8.16 Locals (since 1.16.0)

`HookContext.local(String name)`, `local(Class<T> type)`, `local(Class<T> type, int n)` and `localNames()` read the target method's local variables at the hook's spot: the head, a return, or a call (8.14), in intercept hooks.

- The locals are the method's `LocalVariableTable` entries whose scope covers the spot, `this` excluded, ordered by slot; "parameters" are those in the parameters' slots. Their values at the spot are boxed and passed after the arguments; nothing writes them back.
- `local(name)`: the entry named `name` (the innermost when two share it). `local(type, n)`: entry `n` (from 0, by slot) among the non-parameter entries whose descriptor is exactly `type.descriptorString()`; `local(type)`: the only such entry. `localNames()`: `name: type` for every entry, parameters first.
- Asking for one that isn't there throws `IllegalArgumentException` naming what is. A site captures locals only when one of its hooks may read them: a lambda whose body (or a method of its own class it calls, as for effects, 4 levels deep) calls `local` or `localNames`, or a hook RGCT can't read. Elsewhere, and in methods without a local variable table, those calls throw `IllegalStateException` saying so.
- Locals don't count as an effect: a hook that only reads them is `[reads only]`.
- `setLocal(String name, Object value)` and `setLocal(Class<T> type, int n, T value)` (since 1.17.0) store a new value for a non-parameter entry (a parameter: `IllegalArgumentException`, use `setArg`); a primitive's box MUST be exactly the local's (else `IllegalArgumentException`), a reference is cast on the way back. After the intercept hooks at the head or a call return (and the arguments are written back), the site stores every captured non-parameter local back into its slot. At a return, and at a site none of whose hooks may set locals (`setLocal` called in the lambda or a method of its own class, or a hook RGCT can't read), `setLocal` throws `IllegalStateException` saying why. A hook that may set locals has the effect `changes locals` (4, 8.13).
- These methods live on `io.github.hronosin.miracle.rgct.Here`; `HookContext`'s delegate to it. Wraps (8.15) get one too, since 1.17.0: `original.here()` in a wrapper (any other `Redirect.CallN`/`DoN` throws `IllegalStateException`), and `modifyArg(Call, int, Redirect.ModifyHere<T>)` / `modifyResult(Call, Redirect.ModifyHere<T>)`, whose `change` takes `(value, here)`. A wrapped call whose layers may read locals passes the locals in scope (as above) in one `Object[]` after the call's values; every layer at that call sees the same array, so a change shows to the layers inside it, and when a layer may set locals, the array is stored back into the slots after the call returns.

### 8.17 Fields (since 1.18.0)

`Rgct.harvest(owner, name, descriptor)` and `Rgct.sow(owner, name, descriptor)` name the reads (`getfield`, `getstatic`) and the writes (`putfield`, `putstatic`) of a field, `descriptor` being its field descriptor (`V`, a method descriptor or an empty one is refused at once). Each is a `Rgct.Call` for a pseudo-method named `<field>` + `name` (never a real method's name: the JVM allows no `<` but in `<init>` and `<clinit>`), of descriptor `()<descriptor>` for a read and `(<descriptor>)V` for a write, and is accepted wherever a `Call` is: `redirect`, `wrap`/`wrapVoid`, `modifyArg`/`modifyResult`, `atCall`/`afterCall`/`interceptCall` (8.4, 8.14, 8.15).

- An instruction matches when it's a read or a write as named, of a field of that name and type, through `owner` or a subtype of it; static ones as `invokestatic` calls (no receiver), others with the object first.
- The innermost layer of a wrap reads or writes the field itself (a constant getter or setter method handle).
- Labels, in the report and `miracle.lock`: `harvest <owner>.<name>:<descriptor>` and `sow <owner>.<name>:<descriptor>`.
- `miracle-bake` translates the three strings as a field reference (6.2), and checks the field on every version.

### 8.18 Encores, eggs and henshin (since 1.19.0)

**Encores.** `Rgct.Call.encore(int n)` returns the same call limited to its `n`th time in the target method (from 0, in the order of the method's code; `n < 0`, or an encore of an encore, is refused). Every patch that takes a `Call` takes one: a redirect, wrap, `modifyArg` or `modifyResult` applies only to the instruction that is the call's `n`th match there (counted per patch and per method); for a hook at a call (8.14) it is the same as the `nth` argument, and giving both, different, is refused. Two redirects of the same call conflict (8.4) unless they have different encores. A `new` takes no encore. Labels add ` #<n>`; a method making the call fewer than `n + 1` times gets the warning of 8.14/8.15, with "that many times".

**Eggs** (`@io.github.hronosin.miracle.rgct.AbOvo`). On a default method of a graft (8.12) taking no parameters and returning exactly the type of the graft field named by its `value` (the accessors' full name); refused otherwise, as is a second egg for one field or an egg for a limb. The field gets a private synthetic `boolean <name>$hatched`; the getter, when it's false, sets it and stores the egg's result (called on the object) into the field before reading it; the setter sets it too. The report adds ` (ab ovo)` to the field.

**Henshin** (`@io.github.hronosin.miracle.rgct.Henshin`). On a field limb's setter (refused anywhere else). When the target class is transformed, the field the limb names loses `ACC_FINAL`, and the setter writes it instead of being dead. The report adds ` (henshin!)` to the limb; `miracle.lock`'s graft line ends in `, henshin`.

### 8.19 OPWGB: Fabric mods (since 1.21.0)

**RGCT, for it.** `Rgct.Call.element()`, on a `harvest` of an array-typed field (refused otherwise), names the first array load (`xaload`) after each read of that field: a pseudo-method `<element>` + `name`, static, of descriptor `(<array descriptor>I)<component descriptor>`, accepted wherever a `Call` is; the innermost layer of a wrap is `MethodHandles.arrayElementGetter`; labeled `harvest <owner>.<name>[]:<component descriptor>`. `Here.self()` is the target method's `this` where it is in scope (since 1.21.0 the locals of 8.16 include it, `localNames()` not listing it; `IllegalStateException` in a static method or a constructor), and `Here.arg(int n)` the method's argument `n` (from 0, `this` not counted). `ClassTarget.graftAsIs(Class<?> iface)` grafts as `graft` (8.12) without the prefix rule and with superinterfaces allowed: their abstract methods MUST be the graft's defaults or the target's, and those that neither the target nor a superclass declares, nor a graft on a superclass provides, are warned about when the class loads. For every graft, a limb whose accessor is a public, non-static, non-abstract method of the target already is no longer refused: the target's own method answers it.

**The loader.** A jar in the mods folder with `fabric.mod.json` and without `miracle.mod.toml` is a Fabric mod. Without a mod of id `opwgb` in the folder, each is warned about (`<jar> is a Fabric mod. MiracleLoader runs it through OPWGB (Old Problems Will Go Back): put opwgb.jar in mods/ too. Until then, skipping it.`) and skipped. With it, each is translated by `io.github.hronosin.miracle.opwgb.translate.Translator.translate(Path in, Path out, Function<String, byte[]> classes)` from OPWGB's jar, loaded in a class loader of its own over the platform loader, before any mod's class; `classes` gives a class's bytes by internal name from the game's class path, else the JDK. The result is kept in `.miracle/translated/` beside the mods folder, as `<jar name>-<12 hex of the jar's SHA-256>-<8 hex of OPWGB's>-<game version>.jar`, or, when it can't be translated, the reasons as `<same>.why.txt`; either is reused while it exists, and files there that the current jars don't name are deleted. Translations are discovered with the folder's jars (8.2); any jar that can't be translated stops the game: `A Fabric mod can't come back yet (...)` (or `<n> Fabric mods can't...`), each jar with its reasons.

**The translation.** The output keeps every entry of the input but the manifest (replaced by one without digests) and the signature files directly in `META-INF/` (`*.SF`, `*.RSA`, `*.DSA`, `*.EC`, `SIG-*`), replaces mixin classes, adds graft interfaces, `miracle.mod.toml` (id, name, version, authors and icon from `fabric.mod.json`, and since 1.47 its description, contributors, license and links: 8.48; `entrypoint = "io.github.hronosin.miracle.opwgb.run.Translated"`; `depends` on `opwgb` and the mods `fabric.mod.json` depends on, but `minecraft`, `java`, `fabricloader`, `mixinextras` and Fabric API's) and `META-INF/opwgb/plan.txt`. Refused (with each reason): an id MiracleLoader doesn't take; anything `exhume` marks `NOT` (5.2); Fabric API classes; Fabric Loader or Mixin classes OPWGB's jar doesn't have; and what the rules below can't do. (Until 1.22.0 also nested jars, `preLaunch` entrypoints and entrypoints naming a method or field: 8.20.)

- A class mixin `M` on target `T` (each target its own) becomes the interface `M$Opwgb` (`M$Opwgb<i>` for target `i` from 1 of several), extending `M`'s interfaces: its `@Shadow` instance fields become field limbs `<prefix>limb$<M>$<name>` (`<M>` the mixin's simple name, `$` as `_`; since 1.22.0, before it without `<M>$`) (getter; setter when some code of `M` writes the field, with `@Henshin` when it's `@Mutable`), its `@Shadow` or abstract instance methods method limbs `<prefix>limb$<M>$<name>` (the `@Shadow` prefix, `shadow$` by default, stripped from the member's name), its other instance fields graft fields `<prefix>field$<M>$<name>` (the mod's prefix stripped from `name` first), whose initializers in `M`'s only constructor, when they're anything but a 0, `false` or `null` constant and use no locals or branches, become eggs `<accessor>$ovo`; its instance methods become public default methods, named `<prefix><M>$<name>` unless they implement an abstract method of `M`'s interfaces (before 1.22.0 `<prefix><name>`, or the name itself when it started with the prefix). In their code `aload 0` is followed by a `checkcast` to `T`, or `T`'s nearest public superclass; `M`'s fields and methods are reached through the interface; `M` in a type is the interface; method handles to `M`'s instance methods are the interface's. `M` keeps its static members, made public, its superclass `Object`, no interfaces and no constructor. With no instance members and no interfaces, there is no interface. Refused: a super call, a synchronized method, other classes naming `M`'s instance members, a constructor doing more than give fields their values, several constructors, a target interface, a target the game lacks (one outside `net/minecraft/` and `com/mojang/` is left out instead). (Until 1.22.0 also what `M` inherits, static `@Shadow`s and static methods using `M`'s instance members: 8.20.)
- An accessor mixin (an interface) stays itself: each abstract `@Accessor` gets `@Limb(field = "<T>#<field>")` (the field: its `value`, else the name without `get`, `is` or `set`, as `T` has it), with `@Henshin` when `@Mutable`; each `@Invoker`, `@Limb(method = "<T>#<method>")` (`value`, else the name without `call` or `invoke`). Refused: several targets, other abstract methods (until 1.22.0 also static ones and constructor invokers: 8.20).
- The plan has one line per item, tab-separated: `entry <main|client|server> <class>`; `config <file> <package> <plugin|->`; `mixin <class> <common|client|server> <target> <interface|->`, then that mixin's `inject`, `overwrite` and `wrap` lines. A method selector is matched against the game's target: each method of that name (and descriptor, when given) is a line; none is refused unless `require` (its own, else the config's `injectors.defaultRequire`, else 0) is 0. A handler is the interface's default method (called on the object) or `M`'s static method.
  - `@Inject` at `HEAD` → `interceptHead`; at `RETURN` or `TAIL` → `interceptReturn`. The handler takes the method's arguments (all or none) and a `CallbackInfo`, or `CallbackInfoReturnable` (with the return value at a return); cancelling cancels (with its return value), at a return sets the return value.
  - `@Overwrite`, or an instance or static method of `M` without injection or `@Unique` that `T` declares with its name and descriptor (static alike) → `interceptHead` calling it with the arguments and always cancelling with its result.
  - `@Redirect`, `@WrapOperation`, `@WrapWithCondition` at `INVOKE` or `FIELD` (`opcode` choosing read or write, a read without one; `args = "array=get"` the element) → `wrap`/`wrapVoid` of that call (`encore` for `ordinal`): a redirect's handler gets the call's values, a `@WrapOperation`'s also an `Operation` calling `original`, a `@WrapWithCondition`'s decides whether `original` is called; extra handler parameters are the method's arguments (`here.arg`), an instance handler's object `here.self()`. `@ModifyArg` (`index`, else the only argument of the handler's type) → `modifyArg`; `@ModifyExpressionValue` → `modifyResult`; `@ModifyReturnValue` → `interceptReturn` setting the return value.
- When the mod's `transform` runs, each config's plugin, if any, is made once (public no-argument constructor) and gets `onLoad(<package>)`; a mixin applies when its side is `common` or the running one, and the plugin's `shouldApplyMixin(<target>, <mixin>)` says yes. Then its interface is grafted with `graftAsIs`, and its lines registered. The log says `[OPWGB] <id>: <n> mixin(s) applied[, <m> left out by the mod's own config (<names>)]`. In `onLaunch`, entrypoints are made (public no-argument constructor) and run: `main` ones (`ModInitializer.onInitialize`), and `client` ones on a client, `server` ones on a server.
- OPWGB's jar provides, in their packages: Fabric's `ModInitializer`, `ClientModInitializer`, `DedicatedServerModInitializer`, `EnvType`, `FabricLoader` (every MiracleLoader mod as a `ModContainer` of type `fabric` without custom values; `minecraft`, `fabricloader` and `java` loaded too; the game folder the working directory, `config/` in it), `MappingResolver` (every name maps to itself), `ModContainer`, `Version`, `ModMetadata`, `CustomValue`; Mixin's `CallbackInfo`, `CallbackInfoReturnable`, `CancellationException`, `IMixinConfigPlugin`, `IMixinInfo`, `MixinService` (whose bytecode provider gives a class node, carrying the name only, when the context class loader has the class file, and throws `ClassNotFoundException` otherwise), `IMixinService`, `IClassBytecodeProvider`, ASM's `ClassNode` (a name only); MixinExtras' `Operation`.

### 8.20 Sesame, after a call, and OPWGB's second round (since 1.22.0)

**Sesame.** `ClassTarget.sesame(Rgct.Sesame how)`, `sesame(how, String field)` and `sesame(how, String method, String descriptor)` open the target class, one of its fields, or one of its methods as it loads: what an access widener does under Fabric. `Rgct.Sesame` is `ACCESSIBLE`, `EXTENDABLE` or `MUTABLE`.

- The class: made `public` (and, in its `InnerClasses` entry, the same); `EXTENDABLE` also takes `final` away.
- A field: `ACCESSIBLE` makes it `public`; `MUTABLE` takes `final` away. `EXTENDABLE` of a field is refused at registration.
- A method: `ACCESSIBLE` makes it `public` (a private instance method that isn't a constructor becomes `final` too, so calls to it stay what they were); `EXTENDABLE` makes it at least `protected` and not `final`. `MUTABLE` of a method, or a descriptor not starting with `(`, is refused at registration.
- A member the class doesn't have gets a warning when the class loads: `mod '<id>' opens <class>'s <label>, which it doesn't have`. The report lists `<sesame>  opens  <- <mod>  [<how> <field|method> <name>[<descriptor>]]`; `miracle.lock` pins `<class> sesame [<label>]`, and Gameplay (8.13) doesn't count it.

**After a call.** `MethodTarget.interceptAfterCall(Call, ContextHook)` (and with an `int nth`) is `interceptCall` (8.14) run right after the call returns, before anything uses what it returned (which stays on the operand stack, below the hook's work; a cancel returns from there). Its locals are those in scope at the call. Reported as `intercept@AFTER_CALL <call>`.

**OPWGB.** What 8.19 refused and now translates:

- *The access widener* (`accessWidener` in `fabric.mod.json`; access widener v1 and v2, class tweaker v1; `transitive-` kinds as the plain ones; the namespace MUST be `named` or `official`): each line becomes a plan line `sesame <accessible|extendable|mutable> <class> <member|-> <descriptor|->`, `inject-interface <class> <interface>` for an interface put on a game class (grafted as it is). The log line adds `, <n> thing(s) of the game opened for it (its access widener, what its mixins reach)`. A file `fabric.mod.json` names but the jar hasn't got, an unknown kind or another namespace is refused.
- *What the mixins reach*: whatever of the game a graft or what's left of `M` names (a class, a field, a method, a constructor) that isn't public is opened (`accessible`), the JDK's aside: under Mixin that code was the target's own, in its package; here it's the mod's. These sesames are plan lines like the access widener's, and counted with them.
- *Static `@Shadow`s*, fields and methods: reached on the class that declares them (the target or a superclass), opened with `sesame` when not public (`accessible`; a final field written: `@Mutable` required, and `mutable`). The translator's own sesames are plan lines too.
- *What `M` inherits* (its superclass, which the target inherits too; refused when that superclass is the mod's own): fields and methods reached on the class that declares them, `invokevirtual`/`invokeinterface`/`invokestatic` as declared, opened when not public. A method of one of `M`'s interfaces is called through that interface. Method handles to them likewise.
- *Static methods using `M`'s instance members* (through a cast to `M`): with one target, translated like instance code (a cast to `M` is a cast to `T`; `M` in a descriptor is the interface); with several, refused. In instance code too, a cast to `M` is now a cast to `T`, so what it inherits can be called on it.
- *Static accessors and invokers*: a static `@Accessor` (getter or setter) reads or writes the static field directly, a static `@Invoker` calls the static method, and an `@Invoker` of `<init>` (or one named `new…`/`create…`/`call…`/`invoke…` returning `T`, with no such method) makes a `T`: each opened when need be.
- *`@Inject` at a call*: at `INVOKE` or `FIELD` with `shift` unset or `BEFORE` → `interceptCall`, with `AFTER` → `interceptAfterCall` (`ordinal` the `nth`); the plan line is `inject <method> <descriptor> <head|return|call|aftercall> <owner> <handler> <descriptor> <self> <cancellable> <require> <call kind|-> <owner|-> <name|-> <descriptor|-> <ordinal> <locals|->`. `shift = BY` since 1.29 (8.26).
- *Locals*: `@Local` parameters (MixinExtras), `@ModifyVariable` and old-style capture (`locals = LocalCapture.…`, the handler's parameters after the `CallbackInfo` being the body's locals in slot order) are worked out when translating, from the game method's local variable table at each spot the injection lands (the head, each return, each matching call), by Mixin's rules: `index`, else `name`, else `ordinal` among the locals of exactly that type, else the only one of it; arguments count unless `argsOnly`. The answer, the same at every spot or refused, is an argument's number or a local's name; at run time the handler gets `HookContext.arg`/`local` (or `Here`'s in a wrap). A `LocalRef` (`LocalRef<T>`, `LocalIntRef`…, OPWGB's stand-ins) holds the value; what the handler sets in it goes back with `setArg`/`setLocal` after the handler returns (not at a return; a wrap can't set an argument: refused). Without the game's classes, or without a local variable table, refused.
- *`@ModifyVariable`* at `HEAD`, or at a call (`shift` as above), with its discriminator as `@Local`'s: an intercept that reads the value, calls the handler (the value, then the method's arguments if it takes them, then its `@Local`s) and stores what it returns (`setArg` or `setLocal`). Plan line `variable`, laid out as `inject` with the value's token instead of `cancellable`. At a return, `STORE` or `LOAD`, refused.
- *`@Share`*: a `LocalRef` shared by the handlers of one mixin (or its `namespace`) for one call of the target method. A method with any gets an `interceptHead` (registered before the handlers) that pushes a frame for this thread and method, and an `interceptReturn` (after all of the mod's) that drops it; a value starts as its type's zero. A call ending in an exception leaves its frame; each method's frames are capped at 256 per thread.
- *A bare method name* (no descriptor, no `*`) means one method, as Mixin takes it: of several overloads, the only one the handler fits (static where it is, taking all of its arguments or none), else the first. `name*` means every overload. Of several selectors, only all of them missing counts against `require`.
- *Jar-in-jar*: before translating, `io.github.hronosin.miracle.opwgb.translate.Nested.unpack(List<Path> jars, Path dir)` lets out every `META-INF/jars/*.jar` of the Fabric mods (and of those inside them), each id once (its newest version, compared number by number), a nested Fabric mod only if its id is one Fabric Loader accepts (`[a-z][a-z0-9_-]{1,63}`: the id names a file, so `../` can't climb out; such a jar stays inside, silently), none whose id a jar of the folder has, nor Fabric Loader's, Fabric API's (`fabric-*`) or MixinExtras': into `.miracle/translated/nested/`, as `<id>-<12 hex of its SHA-256>.jar`. A Fabric mod among them is translated like the folder's; a plain library (no `fabric.mod.json`) becomes a library mod as it is, `miracle.mod.toml` added (`id` and `version` from its file name, `library = true`). The translation leaves `META-INF/jars/` out.
- *Entrypoints*: every key of `fabric.mod.json`'s `entrypoints` is a plan line `entry <key> <value>` (`entry <key> <value> <adapter>` for one naming a language adapter, since 1.46: 8.44); `FabricLoader.getEntrypoints(key, type)` and `getEntrypointContainers` make them as Fabric does: a class's instance (one per class and mod), `Class::field` a static field's value, `Class::method` that method as `type` (an instance one bound to the class's instance). In `onLaunch`: `preLaunch` ones (`PreLaunchEntrypoint`), then `main`, then the side's.
- *More stand-ins*: Fabric's `EntrypointContainer`, `PreLaunchEntrypoint`, `EntrypointException`, `SemanticVersion` and `Version.parse` (semantic versions with wildcards, prereleases and builds, compared as Fabric does), `VersionParsingException`, `ModOrigin`, `Person`, `ContactInformation`, `ModEnvironment`; `ModMetadata` answers from the mod's `fabric.mod.json` (description, authors, contributors, contact, license, icon, environment, provides, custom values); MixinExtras' `MixinExtrasBootstrap`, `LocalRef` and its eight primitive kinds.

### 8.21 Implement, Nomen, and Miracle Embroidery (since 1.23.0)

**Implement.** `ClassTarget.implement(String iface)` adds `iface` (a binary name, with dots; one with `/` or blank is refused at registration with an `IllegalArgumentException`) to the interfaces of the target class as it loads, after the ones it has, once (an interface the class already lists isn't added again). Nothing is loaded at registration and nothing is checked of the interface's methods: what the class doesn't have is the interface's defaults, or `AbstractMethodError` when called. The target may be an interface (it then extends `iface`). The report lists `<implements>  adds  <- <mod>  [implements <iface>]`; `miracle.lock` pins `<class> sesame [implements <iface>]`; Gameplay (8.13) doesn't count it.

**Nomen.** An abstract getter or setter of a graft (8.12) annotated `@io.github.hronosin.miracle.rgct.Nomen` (runtime retention, `String value()`) names the JVM field of its slot in the target class: `value` instead of the accessors' name, and the field is `public synthetic` instead of `private synthetic`. Refused at registration: a `value` that isn't a Java identifier (letters, digits, `_`, `$`, not starting with a digit), a getter and setter naming two names, `@Nomen` on a limb, and, for a strict graft (`graft`, not `graftAsIs`), a `value` not starting with the mod's prefix. When the class loads, a `value` the class already has as a field name (its own, or any graft field's accessors' name on it), or that an earlier `@Nomen` of the class took, isn't used: the field keeps its accessors' name, with a warning (`RGCT: <mod>'s graft <Interface> names its field <value> on <class>, which already has one of that name: it's <accessors' name> instead.`). An egg's (8.18) "hatched" flag is named `<field name>$hatched`. The report shows ` (nomen <value>)` after the slot. Reflection reads and writes the field directly: an egg hatches only through the getter.

**OPWGB 1.2** (with loader 1.23.0):

- A class mixin's own field `f` becomes a graft field whose getter carries `@Nomen("f")`, so `Class.getDeclaredField("f")` on the target finds it, as under Mixin.
- A game interface in a mixin's `implements` isn't a superinterface of the graft interface any more: it's a plan line `implement <target> <interface>` after the mixin's line, run as `implement`. An access widener's `inject-interface` of a game interface likewise. An interface mixin (an accessor or a duck) that extends game interfaces drops them the same way; it's grafted only when it has abstract limbs; its static injectors become handlers like a class mixin's (8.19); its private static methods are made public.
- *Entrypoint timing.* On a client (the game's class path has `net/minecraft/client/Minecraft.class`), `main` then `client` entrypoints of every translated mod run in `Minecraft.<init>(GameConfig)`, right after it sets its `gameThread` field (an `afterCall` on that `sow`): before options are read, so the mods' key mappings are saved with them. `preLaunch` runs in `onLaunch` as before. On a server, `main` then `server` run inside `Bootstrap.bootStrap`, just before its call of `BuiltInRegistries.bootStrap`. Without the game's `Minecraft` and `Bootstrap` (OPWGB's test game) all run in `onLaunch`, as in 1.22.
- *Registries freeze after the mods*, as under Fabric: in `Bootstrap.bootStrap`, the calls of `BuiltInRegistries.bootStrap()`, `CreativeModeTabs.validate()` and `LootContextParamSets.validate()` are wrapped (`wrapVoid`): on a client skipped, then made reflectively in that order, followed by `Bootstrap.validate()` (whose call in the client's `Main.main` is skipped), right after the client entrypoints; on a server run in place, after the entrypoints.
- *What a mod calls.* For every member reference in the jar to a class of OPWGB's or Embroidery's stand-ins (`net/fabricmc/`, `org/spongepowered/`, `com/llamalad7/`, `org/objectweb/asm/`) that the jar doesn't have itself, the stand-in (or what it extends or implements) MUST declare it with that name and descriptor; else refused: `it calls <Class>.<member>(<parameter types>), which OPWGB[ and Miracle Embroidery] don't stand in for yet` (since 1.31 with the parameters' simple names, `FlammableBlockRegistry.add(TagKey, int, int)`: a method may be there by one signature and not another). With Embroidery, every method reference to a game class that neither the class nor its supertypes declare, and that `injects.txt` (below) lists for an interface Fabric API injects into that class or one of its supertypes, MUST be declared by Embroidery's stand-in of that interface; else refused: `it calls <Class>.<method>(), which Fabric API adds to the game and Miracle Embroidery doesn't yet`. Methods no Fabric API interface adds aren't checked.
- *Fabric API* (a class under `net/fabricmc/fabric/`) is taken from Embroidery: OPWGB's translator is given the `miracle-embroidery` jar of `mods/` (by id) in its class loader; the cache key of a translation includes the first 4 bytes of that jar's SHA-256 after OPWGB's 8. Without it, a mod naming Fabric API is refused: `it needs Fabric API (<modules>), which is Miracle Embroidery's to bring: put miracle-embroidery.jar into mods/ too`; with it, a class Embroidery lacks: `it needs of Fabric API what Miracle Embroidery doesn't bring yet: <classes>`. The translation's `depends` adds `miracle-embroidery` when the mod names Fabric API; a dependency is dropped as Fabric API's only when its id is `fabric`, `fabric-api`, `fabric-api-base` or `fabric-<name>-v<n>` (so `fabric-language-kotlin` stays).
- *A dedicated server* (the game's class path has `net/minecraft/server/MinecraftServer.class` and not `net/minecraft/client/Minecraft.class`), as under Fabric: a config's `client` mixins (and those of a config whose `environment` is `client`) are left out of the reading and the translation; a mod whose `fabric.mod.json` says `"environment": "client"` is translated into its `miracle.mod.toml` and a plan of one line, `client-only`, and nothing else of it runs (`[OPWGB] <id>: a client mod, left out on a dedicated server (as under Fabric)`).
- Stand-ins: `FabricLoader.getRawGameVersion()`, `SemanticVersion.compareTo(SemanticVersion)` and `compareTo(Version)`; `ModContainer.getOrigin()` (a path origin with the mod's jar).

**Miracle Embroidery 0.1.** `miracle-embroidery.jar` is a mod (id `miracle-embroidery`, `depends = ["miracle>=1.23.0", "miracle-toolchain>=1.23.0"]`, entrypoint `io.github.hronosin.miracle.embroidery.Embroidery`). Its classes in `net.fabricmc.fabric.api` have Fabric API's names and signatures; its code is its own.

- In `transform`, the translated mods are the mods whose jar has `META-INF/opwgb/plan.txt`. None: nothing is done. Otherwise their classes' constant pools are read (the *pattern*: every class and member named), and each hook below is installed only when a class or member of the API that needs it is named. The log says `[Embroidery] for <n> Fabric mod(s): <what was stitched>`.
- `EventFactory.create(Class)` (since 0.10) makes an event of an interface whose invoker calls every listener in the order registered and returns nothing, a listener's exception passed on as thrown (Fabric's `INVOKE_ALL` with `PROPAGATE`); default methods run as written, and the invoker is equal only to itself. A class that isn't an interface is refused (`EventFactory.create(<name>): an interface`). Fabric 0.170.0's other new forms (`Behavior`, `ExceptionHandling`, `invoker`, `invokerUntil`, `invalidate`) aren't there yet; the events of 0.11 that stop on a `false` (`ALLOW_LOAD`, `ALLOW_DEATH`) are array-backed, with the same effect.
- `EventFactory.createArrayBacked` and `createWithPhases` make events whose invoker is rebuilt from all listeners, phase by phase, at each `register` and `addPhaseOrdering`. Phases are ordered by the orderings given (a topological order, ties in the order phases were first named; `createWithPhases`' phases ordered as given); a cycle is broken at its first named phase, all listeners still called. `addPhaseOrdering(p, p)` throws `IllegalArgumentException`. An event with no listeners calls the empty invoker when one was given, else the factory's of an empty array.
- Events and their game hooks: `ServerLifecycleEvents` `SERVER_STARTING` (before `MinecraftServer.initServer` in `runServer`), `SERVER_STARTED` (before `runServer` first builds the server status, `initServer` done: since 0.11.1; before, at `loadLevel`'s return, ahead of what `initServer` does after it, the integrated server's MOTD, a dedicated server's "Done"), `SERVER_STOPPING`/`SERVER_STOPPED` (`stopServer`'s head and return); `ServerTickEvents` (the server's: before `tickServer` calls `tickChildren`, the tick already counted, and at its return, both only on a tick that gets that far, so not while a server paused when empty skips them (since 0.11.1; before, at its head and every return, paused or not); `ServerLevel.tick`, start and end); `ClientTickEvents` (`Minecraft.tick`; the level's start at the head of `ClientLevel.tickEntities`, before the entities tick, since 0.11.1, and its end at `ClientLevel.tick`'s return); `ServerEntityEvents.ENTITY_LOAD`/`UNLOAD` (`ServerLevel$EntityCallbacks.onTrackingStart`/`End`); `ServerPlayerEvents.COPY_FROM` (`ServerPlayer.restoreFrom`); `AttackBlockCallback` (server: `ServerPlayerGameMode.handleBlockBreakAction` with `START_DESTROY_BLOCK`, for a block within the player's reach and the world (since 0.11.1); a non-`PASS` result cancels it and resends the block, and its block entity's data when it has one; client: `MultiPlayerGameMode.startDestroyBlock`); `PlayerBlockBreakEvents` in `ServerPlayerGameMode.destroyBlock`: `BEFORE` (a `false` firing `CANCELED` and returning false) before it calls `Block.playerWillDestroy`, so only for a break the game itself allows (a tool that can break it, a game master block, adventure mode); `AFTER`, with the state seen at `BEFORE`, before `Block.destroy`, so only when the block was removed, and before its drops and the tool's wear (both since 0.11.1; before, at the head and at a `true` return); `CommandRegistrationCallback` (the return of `Commands.<init>`, with its selection); `ServerPlayConnectionEvents`/`ClientPlayConnectionEvents` `JOIN` and `DISCONNECT`: the server's `JOIN` before `PlayerList.placeNewPlayer` makes the abilities packet (the login packet sent, the player not yet in the list or the level, so what a listener sets of the player still goes out; since 0.11.1, before at its return), the client's at `ClientPacketListener.handleLogin`'s return, each followed by the channels that side hears; `DISCONNECT` at `ServerGamePacketListenerImpl.onDisconnect` and `ClientPacketListener.onDisconnect`.
- **Since 0.11** (with 1.36), most of the lifecycle events, each hooked only when a translated mod names it:
  - `ServerLifecycleEvents`: `START_DATA_PACK_RELOAD` at the head of `MinecraftServer.reloadResources(Collection)`, with the resource manager in use; `END_DATA_PACK_RELOAD` when the future it returns completes. The future is replaced by one that fires on the server's executor, with the manager in use by then and `success` (no exception), as Fabric's `handleAsync` does. Asked on the server's thread, the game waits for the reload itself, so it ends before the call returns. `BEFORE_SAVE`/`AFTER_SAVE` at the head and the return of `saveAllChunks(ZZZ)`, with its second and third arguments (flush, force). `SYNC_DATA_PACK_CONTENTS` with `joined` true before the recipes packet is made in `PlayerList.placeNewPlayer`, and false for each player where `PlayerList.reloadResources()` makes the tags packet.
  - `CommonLifecycleEvents.TAGS_LOADED`: on a server, at the return of `ReloadableServerResources.updateComponentsAndStaticRegistryTags()`, with the composite registries of the `LoadResult` that made it (kept from its constructor). On a client, before `CreativeModeTabs.searchTab()` in `ClientPacketListener.handleUpdateTags` (the listener's `registryAccess()`), and before `Connection.setupInboundProtocol` in `ClientConfigurationPacketListenerImpl.handleConfigurationFinished` (its local `registries`).
  - `ServerPlayerEvents`: `JOIN` at the return of `PlayerList.placeNewPlayer`; `LEAVE` at the head of `PlayerList.remove(ServerPlayer)`; `AFTER_RESPAWN` at the return of `PlayerList.respawn`, with (old, returned, its boolean). `ALLOW_DEATH` is asked through the result of `LivingEntity.hurtServer`'s second `isDeadOrDying()` (the one where `tookFullDamage` is in scope), only for a `ServerPlayer` the game says is dying. The first `false` makes the game see a living player (Fabric's redirect through `ServerLivingEntityEvents.ALLOW_DEATH`).
  - `ServerEntityEvents`: `ALLOW_LOAD` at the head of `PersistentEntitySectionManager.addEntity(EntityAccess, boolean)`. The first `false` cancels it (`false` returned) and stops the listeners after it. `EQUIPMENT_CHANGE` where `LivingEntity.collectEquipmentChanges` puts a changed slot into its map: the slot (the key put), and the locals `previous` and `current`.
  - `EntityLoadData` (injected into `Entity` when a mod names it or calls its methods; its hooks also come with `ALLOW_LOAD`): `spawnReason()` is the request's reason, set at the return of `EntityType.create(Level, EntitySpawnRequest)` (null for an entity made otherwise, a player for one). `isLoadedFromDisk()` is `addEntity`'s boolean. Both are kept by the entity's identity, held weakly. Its `hashCode` is its id, which it doesn't have yet when made.
  - `ClientEntityEvents`: `ENTITY_LOAD` at the return of `ClientLevel$EntityCallbacks.onTrackingStart`; `ENTITY_UNLOAD` at the head of `onTrackingEnd`, and for every entity of the old level when a `ClientLevel` is made (joining, another dimension) or at the head of `ClientPacketListener.clearLevel()`. Fabric fires there before the `new ClientLevel`; Embroidery fires at the head of its constructor, which has nothing between.
  - `ClientChunkEvents`: `CHUNK_LOAD` at the non-null return of `ClientChunkCache.replaceWithPacketData`. `CHUNK_UNLOAD` for the chunk it replaces (before the `new LevelChunk`, when there was one), for `drop(ChunkPos)`'s chunk (before `Storage.drop`), and for each chunk `updateViewRadius` finds out of the new range (its `Storage.inRange` false). As with Fabric, leaving a world unloads its entities, not its chunks.
- **Since 0.12** (with 1.37), the rest of the lifecycle module: every public member of its 14 classes, as Fabric API 0.170.0's jar lists them (the self-test compares both ways). Hooks come with the events a mod names, and with what Fabric's own listeners need:
  - `ServerLevelEvents`: `LOAD` right after `MinecraftServer.createLevels` puts a level in the server's map (a wrap of `Map.put`); `UNLOAD` before `stopServer` calls `ServerLevel.close()`. Its first listener, registered by the class itself as Fabric's module registers its own, unloads the block entities of the level's loaded chunks, then every entity in it (`ServerEntityEvents.ENTITY_UNLOAD`); that's why the level hooks also come with `ENTITY_UNLOAD`.
  - `ServerChunkEvents`: `CHUNK_LOAD` at the return of `ChunkStatusTasks.lambda$full$0` (the full step), `generated` unless the step was given a chunk already whole (an `ImposterProtoChunk`), then `CHUNK_GENERATE` for a generated one. `CHUNK_UNLOAD` before the `ChunkMap.save` of `scheduleUnload`'s lambda, for a `LevelChunk`. The class's own first listeners keep each level's loaded chunks (Fabric's `LoadedChunksCache`, here a weak table, in the order they loaded) and unload a let-go chunk's block entities. Fabric registers these in its module's initializer, whose place among the mods' initializers it doesn't promise (in development it shuffles them); Embroidery registers them before any mod's, one of the orders Fabric allows. `FULL_CHUNK_STATUS_CHANGE` one step at a time, each from where the chunk was last said to be (kept per `ChunkHolder`, from `INACCESSIBLE`): up after each of `updateFutures`' three `addSaveDependency` calls (full, block ticking, entity ticking; the first only for a chunk already whole), and from the full step's return up to the holder's status; down before `updateFutures` calls `demoteFullChunk`, from its old status to its new one, for each step the chunk was said to have reached.
  - `ServerBlockEntityEvents`/`ClientBlockEntityEvents`, by the chunk's level (a `ServerLevel`, or a client one): `BLOCK_ENTITY_LOAD` when `LevelChunk.setBlockEntity`'s `Map.put` returns, for a block entity that isn't the one it replaces; `BLOCK_ENTITY_UNLOAD` for the one it replaces (after its `setRemoved()`), before `removeBlockEntity` calls `setRemoved()`, for one `getBlockEntity(BlockPos, EntityCreationType)` finds removed and takes out (the pending tag it may take out first is no block entity, and says nothing), with its chunk, and with its level: on the client, after its entities, when a new `ClientLevel` is made or `ClientPacketListener.clearLevel()` runs.
  - `ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE` at the return of `Minecraft.updateLevelInEngines(ClientLevel, boolean)`, for a level that isn't null.
- **Since 0.13** (with 1.38), the interaction events module, every public member of its classes (58, compared both ways), and `EventFactory` whole (42 members with `Event` and its enums). Each hook comes with the event a mod names:
  - `EventFactory.create(type, behavior[, exceptionHandling])`, `invoker(...)`, `invokerUntil(type, pass[, ...])` (pass values of `Object`, `int`, `long`, `float`, `double`): one invoker over the listeners' single abstract method. `INVOKE_ALL` needs `void`; `FIRST_NON_NULL` answers the first non-null; `STOP_ON_TRUE`/`STOP_ON_FALSE` the deciding answer, the rest not asked; `ALL_TRUE`/`ANY_TRUE` ask everyone; `CHAIN` gives each listener what the one before returned, through the parameter of the return type (exactly one). Pass values compare by `==` (primitives as the JVM does: NaN never passes). A listener's `Exception` is passed on (`PROPAGATE`), skipped (`SUPPRESS`, `SUPPRESS_AND_LOG`), or kept until the rest are done and thrown with the later ones added as suppressed (`ADD_SUPPRESSED`); an `Error` always goes on. What can't be made is refused when the factory is made, in Fabric's words. `create(type)` is `INVOKE_ALL`.
  - Server: `UseBlockCallback` at the head of `ServerPlayerGameMode.useItemOn`, `UseItemCallback` at the head of `useItem`: an answer not `PASS` is returned. `AttackEntityCallback` at the head of `Player.attack`, for a `ServerPlayer`: not `PASS` stops it; the hit result is null. `UseEntityCallback` in `ServerGamePacketListenerImpl.handleInteract` where it takes the item in hand (the entity found, in reach, inside the border), hit at the packet's location plus the entity's position; not `PASS` stops it. `BlockEvents` at the heads of `BlockStateBase.useItemOn`/`useWithoutItem`, `ItemEvents` around `ItemStack.use`/`useOn`'s calls of `Item.use`/`useOn` (what follows a success still follows): a non-null answer replaces the block's or the item's. `PlayerPickItemEvents` around `handlePickItemFromBlock`'s `BlockState.getCloneItemStack` and `handlePickItemFromEntity`'s `Entity.getPickResult`: a non-null stack is picked there (`tryPickItem`, unless empty) and the game's pick, given nothing, ends.
  - The first listeners of `AttackBlockCallback` and `PlayerBlockBreakEvents.CANCELED` are Fabric's own, registered by the classes: a block (its state first) that is `BlockAttackInteractionAware` and answers true fails the hit; a cancelled break sends the client the 27 blocks around it.
  - `FakePlayer`: one per level and profile (weak values), the default `[Minecraft]` with Fabric's UUID; a connection to nowhere. It doesn't tick, can't be hurt, sleep or ride, opens nothing, earns no stats; `PlayerAdvancements.setPlayer` keeps its owner and `award` answers false for one; `calculateGameModeForNewPlayer` answers survival.
  - Client: `AttackBlockCallback` in `MultiPlayerGameMode.startDestroyBlock` where it first asks for the abilities (the game's refusals before it), and in `continueDestroyBlock` there in creative; `UseBlockCallback` in `useItemOn` before its prediction (not for a spectator); `UseItemCallback` in `useItem` before it sends the carried item; `AttackEntityCallback` in `attack` before its first send; `UseEntityCallback` in `Minecraft.startUseItem` before it asks the game mode to interact. An answer not `PASS` is what the method returns (or ends it); a consuming one (for items and entity attacks, `SUCCESS`) still tells the server, through the game's own prediction or packet, so the server's listeners hear it too, as with Fabric.
  - `ClientPreAttackCallback` in `Minecraft.handleKeybinds` before it first asks whether the player uses an item, when the attack key is down or was clicked (the clicks since the last tick); true stops that tick's `startAttack` (false) and `continueAttack` (breaking stopped). `ClientPlayerBlockBreakEvents.AFTER` where `MultiPlayerGameMode.destroyBlock` calls `Block.destroy`, with the state before. `ClientHotbarScrollEvents` around `MouseHandler.onScroll`'s `Inventory.setSelectedSlot`: `ALLOW` (any false keeps the slot), `BEFORE`, the move, `AFTER`, with the scaled scroll.
- **Since 0.14** (with 1.39):
  - Conformance: `test-fixtures/fabric-api-members.txt` lists the public and protected api members of Fabric API 0.170.0 (26.4.1), one section per module Embroidery stands in for (generated with javap from Fabric's jar). The self-test lists Embroidery's public classes under `net/fabricmc/fabric/api/` from its jar (the variant baked for 26.4.1) and requires each to be Fabric's, with each public or protected member Fabric's, same name, descriptor and staticness. Deliberate exceptions are listed with a reason: `MeshQuadCollection.getQuads`/`getAll` give the game the mesh's baked quads (Fabric's give it empty lists and draw through its renderer; Applique draws through the game's).
  - The witness. Switch: the `miracle.witness` system property (plainly `miracle.eventLog`), else `MIRACLE_WITNESS` (plainly `MIRACLE_EVENT_LOG`). `1|true|on|all|*` for every event; `0|false|off`, empty or unset for none; otherwise names separated by commas or spaces: a holder class, a listener interface, or `Holder.FIELD`, simple, nested or qualified. Off, `Woven` wraps nothing and `Event.invoker()` is the factory's object. On, an event made while it's on has its invoker and listeners wrapped in proxies over the listener interface; per firing it logs `[Witness] <Holder.FIELD>(<args>) <n> listener(s): #i <class> -> <answer> | threw <exception>, ...[; stopped by #i, k not asked] => <result> | threw <exception> (from #i, rethrown)`, the arguments taken before the call and cut to 80 characters. In all-events mode an event not named shows 3 lines per span, then `fired N times in the last <span> (3 shown, M folded)`, the span 1 s, then 10 s after the first fold; exceptions are never folded. Calls, their order, answers and exception objects are unchanged (a listener throwing a checked exception it doesn't declare comes out wrapped in `UndeclaredThrowableException`, as through any proxy).
- **Since 0.15** (with 1.40), `fabric-api-lookup-api-v1` and `fabric-transfer-api-v1` whole (every public member of Fabric API 0.170.0's, compared both ways):
  - Embroidery lists the Fabric API modules it brings whole in `META-INF/embroidery/modules.txt` (one module id per line; `#` comments). OPWGB's `FabricLoader` answers `isModLoaded(id)` true for those ids while `miracle-embroidery` is loaded, read once from its jar (`getModContainer` still answers empty for them). The self-test requires the list to equal the modules it checks whole.
  - The transfer module's start (Fabric's `TransferApiImpl` entrypoint: its own storages for buckets, bottles, cauldrons, composters, containers, shulker boxes and bundles) runs the first time any of `ItemStorage`, `FluidStorage`, `FluidVariantAttributes` or `CauldronFluidContent` is initialised, once, before any mod's registration reaches them.
  - Its game hooks come with a translated mod naming a class under `net/fabricmc/fabric/api/transfer/v1`, each where Fabric's mixin is: `setChanged` in `SimpleContainer`, `BaseContainerBlockEntity` and `ListBackedContainer`'s `setItem` (skipped while a storage sets the container, which marks it changed once per commit); the furnace's, chiseled bookshelf's and jukebox's own item setters; the fluid's pickup sound and the bucket's empty sound from a variant's attributes; hoppers (after `getAttachedContainer` in `ejectItems`, `getSourceContainer` in `suckInItems`: no container, then one item through `ItemStorage.SIDED`); the crafter's output; on 26.4 the dispenser's insert-into-container behaviour (a fallback), on 26.3 `DropperBlock.dispenseFrom`.
  - Lookups: a mod naming `BlockApiCache` brings the server's block entity load and unload hooks (caches are invalidated by them); one naming `EntityApiLookup` brings `SERVER_STARTED`, for Fabric's check of entities registered for themselves.
- Networking: `PayloadTypeRegistry` keeps codecs per direction and phase; `CustomPacketPayload$1.findCodec` answers from them for the registered ids. `ServerPlayNetworking`/`ClientPlayNetworking` `registerGlobalReceiver` handlers are called for a payload of their type on the game thread (`handleCustomPayload` intercepted for those types only); `send`, `createClientboundPacket`/`createServerboundPacket` make the game's custom payload packets. On join each side sends `minecraft:register` with its receivers' ids (and, since 8.39, says them while configuring too).
- `KeyMappingHelper.registerKeyMapping` adds the key to `Options.keyMappings` at the head of `Options.load`; `getBoundKeyOf` reads it. `HudElementRegistry` adds elements first, last, or before/after one of the 24 `VanillaHudElements`, drawn around the vanilla element's call in `Hud`. `PictureInPictureRendererRegistry` factories' renderers are added to `GameRenderer`'s list (`modifyResult` of its `List.of`). `ResourceLoader.registerReloadListener`: client listeners added to `ReloadableResourceManager.createReload`'s list, server ones to `ReloadableServerResources.listeners()`.
- `META-INF/embroidery/opens.txt`: Fabric API 26.3's transitive access widener lines (data generation's left out), as `<accessible|extendable|mutable> <class|field|method> <class> [<name> <descriptor>]`; each line whose class (or member) a translated mod names is a `sesame`.
- `META-INF/embroidery/injects.txt`: Fabric API 26.3's injected interfaces (data generation's left out), lines `inject <game class> <interface>`, then each interface's instance methods, `member <interface> <name> <descriptor>`. Each `inject` whose interface Embroidery has, on a server only those of neither `net/minecraft/client/` nor `/api/client/`, and whose interface or one of whose methods' names a translated mod names, is an `implement`. Stood in for in 0.1: `FabricBlockStateModel` (`createGeometryKey`, `particleMaterial`, `materialFlags`, `hasMaterialFlag` of a block in its place: the model's own answers) and `PermissionContextOwner` (`checkPermission(Identifier, PermissionLevel)`: whether a player's or a command source's permissions have that command level, else only `ALL`; `checkPermission(Identifier, boolean)`: the fallback).
- Each translated mod's `data/` and `assets/` are a pack of their own (9.8), whether or not Embroidery is there.

### 8.22 Whole methods, news, constants, super limbs (since 1.24.0)

**`wrapMethod`.** `MethodTarget.wrapMethod(Redirect.WrapCall<n>)` and `wrapMethodVoid(Redirect.WrapDo<n>)` (n from 0 to 9) wrap the target method, which MUST be named with its descriptor (else `IllegalArgumentException` at registration: `a whole method is one method: name its descriptor too`); `<init>` and `<clinit>` are refused (`a constructor or a static initializer can't be wrapped whole`). The wrapper's values are the method's, its object first unless it's static; `original` takes the same. When the class loads, after every other patch of the class: the method's code (and its `Exceptions` attribute) moves into `private static synthetic rgct$wrapped$<name>`, whose descriptor is the method's with the class first for an instance method (the code reads the object from slot 0 as before); the method keeps everything else (flags, signature, annotations) and gets a body that loads its values, calls that method with `invokestatic`, and returns what it returns. That call is then wrapped as 8.15 wraps a call, every `wrapMethod` of the method a layer, outermost first in load order. A wrapper whose `original` has the wrong shape stops the game the first time the method runs (8.15). A method that isn't there, or has no code, gets a warning when the class loads: `RGCT: mod '<id>' wraps <class>#<name><descriptor> whole, but no such method with a body exists. Wrong game version?`. The report says `<name><descriptor>  wrapMethod  <- <mod>  [the whole method]`; `miracle.lock` pins `<class>#<name><descriptor> wrapMethod [the whole method]`; it counts for 8.13.

**News as calls.** `wrap`, `modifyArg` and `modifyResult` (8.15) take a `new`: a constructor reference, or `Rgct.construct(String owner, String descriptor)` (a constructor's descriptor, `(...)V`, else `IllegalArgumentException`), which acts as a call of the constructor's arguments returning the object. Each site is a `NEW`, `DUP`, arguments, `INVOKESPECIAL <init>` of that class; the `NEW` and `DUP` go, and the `INVOKESPECIAL` becomes the wrap site, whose innermost layer is the constructor (or a redirect's replacement of it, 8.5's). A site without the usual `NEW`, `DUP` is left alone with a warning. `encore` counts the class's constructor calls in the method, in order. Labeled `new <class>(<arguments>)`.

**Constants as calls.** `Rgct.constant(int | long | float | double | String value)` names a constant the code loads, as a static call of no arguments returning it, of descriptor `()I`, `()J`, `()F`, `()D` or `()Ljava/lang/String;`: every `ConstantInstruction` (`iconst_*`, `lconst_*`, `fconst_*`, `dconst_*`, `bipush`, `sipush`, `ldc*`) whose value equals it, compared as `String.valueOf` writes it; booleans, chars, bytes and shorts are `int` constants. Taken wherever a call is (`wrap`, `modifyResult`, `redirect`, hooks at a call, `encore`); the innermost layer is `MethodHandles.constant(<type>, value)`. A constant that isn't loaded is warned about as a call that isn't made, saying `never loads that constant`. Labeled `constant <value>:<type descriptor>`. Strings a method builds with `invokedynamic` concatenation aren't loaded constants.

**Super limbs.** `@Limb(superMethod = "<class>#<name>")` (`Limb.superMethod`, since 1.24.0; exactly one of `field`, `method`, `superMethod`, else `IllegalArgumentException`: `a limb reaches for a field, a method or a super method: say which, once`) makes the limb `aload_0`, its arguments, `invokespecial <the class's superclass>.<name><the limb's descriptor>`: what `super.name(...)` in the class does. Unchecked when the class loads: a method no superclass has throws `NoSuchMethodError` when called. Reported as `super limb <name><descriptor>`.

**`this` in a constructor.** In a constructor, past its `super(...)` or `this(...)` call (the first `INVOKESPECIAL <init>` not of a `NEW` the constructor made), the locals of 8.16 include `this`, so `Here.self()` answers there.

**A class loaded too early** (8.4): the refusal names, for each class, the mods patching it (any patch, grafts, sesames and implements included) and who was at work when it was loaded: `<class> (patched by <mods>; loaded by <id>'s entrypoint class, being made (Java checks its code as it loads))`, `... loaded by <id>'s transform())`, or `... loaded before the mods were made)`. `Host.atWork(String)` and `Host.loadedDuring(String)` (default methods) carry it.

**OPWGB 1.3.**

- `@WrapMethod` (one method, by name with or without descriptor, of the target): the handler takes the method's arguments and an `Operation`, in that order, else refused; with `@Local` or `@Share`, refused (`@Share` taken since 1.44.0, 8.38). Plan line `wrap <method> <descriptor> method - - - - -1 <values> <void> <receiver 0|1> <owner> <handler> <descriptor> <self> -`, run as `wrapMethod`/`wrapMethodVoid`; the `Operation` takes the method's arguments alone, the object added below it.
- `@At("NEW")`: its target is `L<class>;<init>(<arguments>)V`, `(<arguments>)L<class>;`, `L<class>;`, `<class>`, or `args = "class=<class>"`. Without the constructor's arguments, the first constructor of the class (in the game's order) whose arguments the handler's start with (for a changed object, whose first value is the class) is taken. Under `@WrapOperation`, `@Redirect` (a wrap that doesn't call `original`) and `@ModifyExpressionValue`; under `@WrapWithCondition` and `@ModifyArg`, refused. Plan lines as other wraps, call kind `new`, name `<init>`. `@Inject` at a `NEW`: since 1.29 (8.26).
- `@ModifyConstant` with `constant = @Constant(intValue | longValue | floatValue | doubleValue | stringValue = ...)` (one value each, `ordinal` taken as the `encore`), and `@At(value = "CONSTANT", args = "<intValue|longValue|floatValue|doubleValue|stringValue>=<value>")` under `@ModifyExpressionValue` and `@WrapOperation`: a `modifyResult`/`wrap` of `Rgct.constant`. The handler takes and returns the constant's type, else refused. `nullValue`, `classValue`, `expandZeroConditions`, no constant, a string with a tab or a line break, or a `@Local`: refused. Plan lines as other wraps, call kind `constant`, the value as the name and its type as the descriptor.
- A mixin's `super.foo(...)` (an `INVOKESPECIAL` of a class's method other than `<init>`, in its instance code) becomes a call of the graft's abstract method `<prefix>super$<M>$foo`, carrying `@Limb(superMethod = "<target>#foo")`. Of an interface's default, refused.

**Miracle Embroidery 0.2.**

- Client commands: `ClientCommandRegistrationCallback`, `ClientCommands` (`literal`, `argument`, `getActiveDispatcher`, `refreshCommandCompletions`), `FabricClientCommandSource` (every method a default: feedback and errors as client system messages, red for errors; the client, its player, level, the player's position and rotation; `getMeta` null; `attended` true). When a translated mod names the event or `ClientCommands`: `ClientSuggestionProvider` implements `FabricClientCommandSource`; at the return of `ClientPacketListener.handleCommands`, a new dispatcher is made, the event fires with it and `CommandBuildContext.simple(registryAccess(), enabledFeatures())`, and each of its root's children whose name the server's tree hasn't got is added to it (for completions); at the head of `sendCommand(String)` and `sendUnattendedCommand(String, Screen)`, the command is executed with the client's dispatcher and the provider as its source, cancelling the send, unless it fails as an unknown command or a parse error (then it goes to the server); another syntax error, or an exception, is shown as an error.
- `PlayerLookup`: `all`, `level`, `tracking` (a chunk, a block position or a block entity: the chunk's players, `ChunkMap.getPlayers(pos, false)`; an entity: its tracker's `seenBy`), `around` (a level's players within the radius).
- `ServerPlayConnectionEvents.INIT` and `ClientPlayConnectionEvents.INIT` at the return of the play listener's constructor (`ServerGamePacketListenerImpl`, `ClientPacketListener`), as Fabric's (since 0.11.1; before, just before `JOIN`). `ClientPlayNetworking.registerReceiver`/`unregisterReceiver` (this connection's, cleared when it's gone; outside a world, `IllegalStateException`), `unregisterGlobalReceiver`, `getGlobalReceivers`, `getReceived`, `getSendable`, `canSend`; `ServerPlayNetworking.registerReceiver`/`unregisterReceiver` (one player's), `unregisterGlobalReceiver`, `getGlobalReceivers`, `getReceived`, `getSendable`, `canSend`, `getSender(ServerGamePacketListenerImpl)`. A connection's own receiver wins over a global one. What each side can send is what the other side's `minecraft:register` named, added to what its `c:register` named while configuring (8.39); a `minecraft:unregister` takes ids away.
- `net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl`: the four registries (`SERVERBOUND_CONFIGURATION`, `CLIENTBOUND_CONFIGURATION`, `SERVERBOUND_PLAY`, `CLIENTBOUND_PLAY`) are its instances, with `get(Identifier)` and `get(Identifier, boolean)` (null when none). A mod naming it gets the payload hooks. The pattern (8.21) counts `net/fabricmc/fabric/impl/` as Fabric API's.

### 8.23 Stores, lambdas, expressions, screens (since 1.25.0)

**Stores as calls.** `Rgct.store(String local, String descriptor)` (`Rgct.STORE` = `"<store>"`; a blank name, `IllegalArgumentException`) names the stores to a local: each `StoreInstruction` whose slot the method's local variable table names `local`, with that descriptor, from the next element on (where the stored value's scope starts). It acts as a call of `(<descriptor>)V` on `java.lang.Object`, `encore` counting such stores in order. Taken by `interceptCall` (before the store; the local still holds what it held) and `interceptAfterCall` (after it: the local's scope is taken one element ahead, so `ctx.local(local)` reads, and `setLocal` sets, the value just stored). `redirect`, `wrap`, `modifyArg` and `modifyResult` refuse it (`IllegalArgumentException`). Without a local variable table no store is named. Labeled `store to <local>`.

**Lambdas as calls.** `Rgct.lambda(String owner, String method, String descriptor)` (`Rgct.LAMBDA` = `"<lambda>"`) names each `invokedynamic` whose bootstrap is `LambdaMetafactory`'s and whose implementation (its second bootstrap argument) is `owner.method` of that descriptor: a method reference to it, or a lambda compiled into it. It acts as a static call of the captured values returning the function made; only `modifyResult` takes it (else `IllegalArgumentException`), whose change gets and returns the function (its innermost layer is `MethodHandles.identity`). The descriptor alone is checked against the bootstrap's, the owner and name by the call's. Labeled `lambda <owner>::<method>`.

**OPWGB 1.4.**

- **Expressions.** An injection whose `@At` value is `MIXINEXTRAS:EXPRESSION` is matched when translating, with the game's method (else refused: `an expression needs the game's method`). Its `@Expression`s (those whose `id` is the `@At`'s, `""` by default) are parsed: literals (numbers with `L`, `F`, `D` suffixes, strings, chars as ints, `true`/`false` as 1/0, `null`), `this`, `?`, names, `a.b`, `a.b(...)`, `b(...)`, `a::b`, `a[i]`, `a.length`, `new T(...)`, unary `-` and `~`, `* / % + - << >> >>> & ^ |`, comparisons `== != < > <= >=`, assignment `=`, parentheses, and `@(...)`; else refused, saying where. Its `@Definition`s (and `@Definitions`) give names: `field` (`L<owner>;<name>:<descriptor>` or without the descriptor), `method` (`L<owner>;<name><descriptor>` or without it), `type`, `local` (a `@Local` by `name`, else by `type`). The target method's code is read, element by element, into trees on a simulated stack (calls, field reads and writes, constants, loads of `this` and of locals, stores, `new` with its constructor, lambdas, arithmetic, array elements and lengths, comparisons by the conditional jump that makes them, returns); a stack the straight reading can't follow is dropped there. Every tree and statement the expression matches gives its targets: the `@(...)` parts, else the whole. A comparison matches its inverse too (javac jumps on the opposite). The `@At`'s `ordinal` picks one target of all, in the code's order. Each target comes to a point: a call (not a constructor or `super`), a field read (`harvest`) or write (`sow`), a constant (as 8.22 names them), a `new` (its constructor), a store (by the local's name, as above), a lambda made; `nth` (the `encore`) is the count of the same before it in the method. For an `@Inject` (or `@ModifyVariable`), a target RGCT doesn't name lands after the closest element before it that it does, skipping only labels that no jump, switch or handler reaches, line numbers, locals' scopes, arithmetic and conversions, loads, and stack operations other than pops; `shift = AFTER` on such a target, a store reached that way, a lambda or a `new` under an `@Inject`, a comparison, or any other target: refused, saying what the expression comes to. `shift = AFTER` makes a point an after-point. A store or lambda under an injection other than `@Inject`, `@ModifyVariable` (a store) or `@ModifyExpressionValue` (a lambda): refused. Plan lines as the injection's own, call kinds `store` (owner `-`, the local's name, its descriptor) and `lambda` (the implementation's owner, name, descriptor), the `nth` as the encore; for a store's after-point, `@Local`s are resolved one element past it. `miracle exhume` reads the expression against the game when it has it, and names each point (`interceptAfterCall(Rgct.store("numberOfButtons", "I").encore(0))`).
- **`INVOKE_ASSIGN`** under `@Inject` and `@ModifyVariable` (with the game's method, else refused): each call of the target (the `ordinal`th), not void, comes to the store right after it (labels, line numbers, locals' scopes and a `checkcast` between), as an after-point; with no store there, the call itself, after.
- **`@ModifyVariable` at `STORE`**: each store whose slot holds, from the next element on, the local the handler names (as 8.18 picks one), the `ordinal`th of them if given, as an after-point; the handler's value is read and set there.
- **`@ModifyArgs`**: a wrap (plan kind `args<receiver count>`) whose handler takes `org.spongepowered.asm.mixin.injection.invoke.arg.Args` (OPWGB's: `size`, `get`, `set`, `setAll`; a wrong index, `null` for a primitive, or a wrong count throws) and returns nothing; the call is made with the arguments it leaves. At a `new` or a constant, refused.
- **A mixin of several targets** (since OPWGB 1.4.1): each target's graft names its fields, limbs and renamed methods with the mixin's simple name and the target's number (`field$CullableMixin1$lasttime`, `field$CullableMixin2$lasttime`), so a class extending two of the targets gets two fields (RGCT refuses one name in two of a mod's grafts, 8.12). The fields keep the mixin's own name in the class (`@Nomen`). With one graft left (the other targets another mod's class), the mixin's static code reaches into that one.
- **`@ModifyReceiver`**: a wrap (plan kind `receiver`) of a call or a field read or write, whose handler takes the receiver and the call's arguments (then the method's, then `@Local`s) and returns the receiver to use; static, a `new` or a constant: refused.

**Miracle Embroidery 0.3.**

- `ScreenEvents.BEFORE_INIT` and `AFTER_INIT` (`(Minecraft, Screen, int width, int height)`) at the head and return of `Screen.init(II)V` and `Screen.resize(II)V`; at the head, the screen's own events are made anew (they're also made the first time they're asked for). Each screen's own: `remove` (after `Screen.removed()` is called in `Gui.setScreen`, the `Gui`'s screen), `beforeTick` and `afterTick` (around `Gui.tick`'s call of `Screen.tick()`, the `Gui`'s screen), `beforeExtract`, `afterBackground`, `afterForeground`, `afterExtract` (at the head of `Screen.extractRenderStateWithTooltipAndSubtitles`, after its calls of `extractBackground` and `extractRenderState`, at its return, with its arguments). Hooked when a translated mod names `ScreenEvents` or `Screens`.
- `Screens.getWidgets(Screen)`: the screen's `renderables` that are `AbstractWidget`s, in order, as a list; `set`, `add` (at an index; at the end) and `remove` change `renderables`, `children` and `narratables` together (an added widget goes before the one it's added before, where that one is, else last). `getFont` is the screen's, `getMinecraft` the instance.
- `ClientLifecycleEvents.CLIENT_STARTED` after `Minecraft.run`'s first write of `gameThread`; `CLIENT_STOPPING` after `Minecraft.exitWorldAndClose`'s first `Logger.info(String)`.

### 8.24 The renderer and model loading (Miracle Embroidery 0.4)

**Applique, Embroidery's renderer.** Fabric API's renderer API (`net.fabricmc.fabric.api.client.renderer.v1`) is stood in for by translating what a mod emits into the game's own quads, which the game then draws as its own (its lighting, ambient occlusion, face culling, chunk layers). `Renderer.get()` is Applique until a mod registers its own (`Renderer.register`, once; a second: `IllegalStateException`, "a renderer is registered already").

- **Quads.** `QuadEmitter`/`MutableQuadView`/`QuadView` as Fabric's: four vertices (position, ARGB color, texture coordinates, light coordinates, an optional normal) and the quad's nominal and cull faces, atlas, chunk layer, items' render types, emissive, shade direction override, ambient occlusion (`TriState`), foil type, shade mode, animated, tint index, tag. A clear quad: white, unlit, no normals, tint −1, the block atlas, `TriState.DEFAULT`, `ShadeMode.ENHANCED`. `cullFace(f)` sets the nominal face too; the nominal face, unset, is the light face. The light face is the one nearest the plane's normal (across the diagonals: (v2−v0)×(v3−v1)). `square(face, left, bottom, right, top, depth)` lays the corners out in the game's order for that face, `depth` in from it; within `CULL_FACE_EPSILON` of the face the quad is culled with it, else not culled. `uvUnitSquare` goes (0,0), (0,1), (1,1), (1,0). `materialBake(material, flags)`: coordinates 0–16 (0–1 with `BAKE_NORMALIZED`) or from the positions (`BAKE_LOCK_UV`, by the nominal face), turned (`BAKE_ROTATE_*`) and flipped (`BAKE_FLIP_U`/`V`), then into the sprite's place; `postMaterialBake` then sets the atlas, animated, and the chunk layer and items' render types as the game works them out for the sprite's transparency. `fromBakedQuad` reads the game's quad (positions, coordinates, face, material: sprite, layer, render types, tint, shade override; emissive at light emission 15). `emit()` runs the pushed transforms in order (one returning false drops the quad), sends the quad on, and clears it.
- **Meshes.** `mutableMesh()`: its emitter keeps a copy of each quad emitted; `immutableCopy()` copies them again; `outputTo(emitter)` emits each through `emitter`.
- **The game's models.** `FabricBlockStateModel.emitQuads(emitter, level, pos, state, random, cullTest)` on every block model: its parts' (`collectParts`), each part's quads by face, a face `cullTest` hides left out, each culled with its face, ambient occlusion `FALSE` for a part without it. `FabricBlockStateModelPart.emitQuads` is that for one part.
- **Drawing.** When a translated mod names anything of the renderer API, `ModelBlockRenderer.tesselateBlock` hands the game, in place of a model whose class declares an `emitQuads` of its own (a mod's, or a wrapper's), a model of that block in its place whose one part is what it emits there (with no face culled by it: the game culls), each quad turned into the game's (`toBakedQuad`, the sprite its own or the atlas's at its coordinates' middle): its light face, layer and items' render types (its own, else what the sprite's transparency makes them), tint, shade override, light emission 15 when emissive; ambient occlusion unless every quad says `FALSE`; the material flags from the quads. Not kept: a color or light of each vertex, normals, shade mode. While a mod's renderer is registered, nothing is changed. `altModelBlockRenderer` runs the game's renderer and emits each quad it lights, with the colors and light it worked out, moved to where it was drawn.
- **Sprites.** `SpriteFinder` of an atlas (`FabricTextureAtlas.spriteFinder()`, or by `QuadAtlas`): the sprite whose bounds hold the coordinates, else the atlas's missing sprite; made again when the atlas's sprites are.
- **Helpers.** `ModelHelper` (face indexes, 6 for none; a quad's transparency over its sprite; its material flags), `ChunkSectionLayerHelper`, `ExtraLightCoordsUtil.smoothMax`, `TriState` (and `BooleanFunction`) of Fabric API's base.
- **Meshes as a part's quads.** `MeshQuadCollection(mesh)` is a `QuadCollection` (its constructor, private in the game, is opened by sesame when a mod names the renderer API; Embroidery's build compiles against an opened copy of the class, never packed: `embroidery/widen.txt`) whose quads, the first time the game asks, are the mesh's turned into the game's (by the face each is culled with, and the rest), its material flags theirs. A part of the game's (`SimpleModelWrapper`) whose quads are one emits the mesh itself, a face `cullTest` hides left out.
- **Items.** `FabricLayerRenderState.emitter()`: each quad emitted is turned into the game's and joins the layer's quads (`ItemQuads.split` again).
- **Atlases being made.** `FabricPreparations.spriteFinder()` (of `SpriteLoader.Preparations`: its sprites) and `FabricMaterialBaker.spriteFinder(QuadAtlas | Identifier)` (of the model bakery's block or item atlas: by its texture or its id; another, null).
- A quad's sprite, for turning it into the game's, is the one it came with only while the middle of its texture coordinates is in it, else what its atlas has there; its transparency is worked out within the sprite's bounds.
- When a mod names anything of the renderer API, every renderer interface Fabric API puts into the game's classes is put in, whatever the mod names (a mod casts to them).
- Not yet: moving blocks' drawing of emitted quads (`FabricBlockModelRenderState`), the submit API, a color or light of each vertex.

**Block getters and blocks.** `FabricBlockGetter` (in `BlockGetter`): `hasBiomes()` and `getBiomeFabric(pos)` from a `LevelReader`, or from the level of the client's `RenderSectionRegion` a chunk section is built from, else false and null; `getBlockEntityRenderData(pos)`: the block entity's `RenderDataBlockEntity.getRenderData()` (null by default). `FabricBlockState.getAppearance(...)` asks the block (`FabricBlock.getAppearance`: the state itself by default); `getProvidedEnchantmentPower`: 1 for a block in `#enchantment_power_provider`, else 0, unless the block says otherwise. `FabricBlock.FabricProperties`: `blockId()` (null before `setId`), `blockIdOrThrow()`.

**`InvalidateRenderStateCallback`**: at the head of `LevelRenderer.allChanged()`, when a mod names it.

**The resource loader (v1).** `addListenerOrdering(first, second)`: `first` reloads before `second`, either a mod's listener or the game's own by `ResourceReloaderKeys` (`BEFORE_VANILLA`, `AFTER_VANILLA`, the client's eighteen and the server's `FUNCTIONS`, known by their listeners' classes; another of the game's is in place, unnamed); the same id twice: `IllegalArgumentException`. Each reload, the listeners are put in order: the game's as they are, between `BEFORE_VANILLA` and `AFTER_VANILLA`; a mod's after `AFTER_VANILLA` unless ordered before something of the game's (then only its orderings place it); each ordering kept; ties as they came. Orderings in a circle: the mods' after the game's, as registered, with a warning. `registerBuiltinPack(id, [subPath = "resourcepacks/" + path], container, [name], activation)`: false without the folder; `ALWAYS_ENABLED`: always on, right above the mods' own packs (MiracleToolChain's `Canon.add`); `NORMAL` and `DEFAULT_ENABLED`: in the client's resource pack menu (`Canon.offer`; false without a `pack.mcmeta`), `DEFAULT_ENABLED` turned on the first time it's seen (noted in `config/miracle-canon-seen.txt`, so a player who turns it off finds it off). `REGISTRY_LOOKUP_KEY` and `FEATURE_FLAG_SET_KEY` are there, not yet filled. `PackActivationType.isEnabledByDefault()`: all but `NORMAL`.

**Model loading.** `ModelLoadingPlugin.register` and `PreparableModelLoadingPlugin.register` (its data loader starts at the head of `ModelManager.reload`, with its shared state and executor). When a translated mod names anything of the model loading API: each time the game's `ModelBakery` is made, every plugin is initialized anew with a new context (the preparable ones with their data, waited for); each block state's model the bakery bakes goes through the context's `modifyBlockModelOnLoad`, then `modifyBlockModelBeforeBake`, is baked, then `modifyBlockModelAfterBake` (its context: the state, the model it was baked from, the baker); each item's through `modifyItemModelBeforeBake`, baked, `modifyItemModelAfterBake` (the item's id, the model it was baked from, the baking context, the transformation). Each event has the phases `OVERRIDE_PHASE`, `DEFAULT_PHASE`, `WRAP_PHASE`, `WRAP_LAST_PHASE`, in that order. `WrapperBlockStateModel` hands everything to the model it wraps. Not yet: `registerBlockStateResolver`, `addModel` (extra models), `modifyModelOnLoad`, `modifyItemModelOnLoad`, `UnbakedModelDeserializer`.

### 8.25 Loads of locals; `this` at calls in a constructor (since 1.26.0)

`Rgct.load(String local, String descriptor)` (`Rgct.LOAD` = `"<load>"`; a blank name: `IllegalArgumentException`) names the loads of a local: each `LoadInstruction` whose slot the table of locals names `local` there, of that descriptor. It acts as a static call `()T` on `java.lang.Object`, `encore` counting such loads in order. Taken by `atCall`/`interceptCall` (before the load: `setLocal` changes what's loaded) and `afterCall`/`interceptAfterCall`, and since 1.48.0 by `modifyResult` (the value loaded this once; the local stays as it was); `redirect`, `wrap`, `modifyArg` refuse it (`IllegalArgumentException`). Labeled `load of <local>`.

The hooks at a call (observers and intercepts, before and after) in a constructor get `this` once the constructor is past its `super(...)` or `this(...)`; before it, as at the head, they get none.

OPWGB 1.5: `@ModifyVariable` at `LOAD` (with the game's method, else refused): each load whose slot holds the local the handler names (as 8.18 picks one), the `ordinal`th of them if given; the handler's value is read and set before it (plan kind `load`). MiracleToolChain's `Canon` (8.24): `add` (always on) and `offer` (in the resource pack menu, on or off at first), for Embroidery.

### 8.26 Comparisons; hooks at a `new`; OPWGB's fifth round (since 1.29.0)

`Rgct.compare(String operator, String descriptor)`, `Rgct.compareToZero(String operator)`, `Rgct.compareToNull(String operator)` (`Rgct.COMPARE` = `"<compare>"`) name the conditional jumps of the method: `if_icmp<op>` (descriptor `I`, `Z`, `C`, `B` or `S`: two ints), `if_acmp<op>` (any reference type: two objects, `==` and `!=` only), `if<op>` (against zero), `ifnull`/`ifnonnull` (against null, `==` and `!=`); another operator, or a primitive descriptor of another kind: `IllegalArgumentException`. The operator is one of `== != < >= > <=`; a jump matches its operator and its inverse (`==`/`!=`, `<`/`>=`, `>`/`<=`), `encore` counting both. It acts as a static call on `java.lang.Object` of `(II)Z`, `(Ljava/lang/Object;Ljava/lang/Object;)Z`, `(I)Z` or `(Ljava/lang/Object;)Z` giving the comparison's value with the operator as named (the jump's inverse: its negation); the code then jumps by what the call gave (`ifne` to the jump's target, or `ifeq` when named as the inverse). Taken by `modifyResult` and `wrap` (`original`: `Comparisons`' method for the operator); the hooks at a call, `redirect`, `modifyArg` refuse it (`IllegalArgumentException`). Wraps of one jump naming the operator and its inverse: the first's operator stands, the others left out with a warning. Labeled `comparison <op> of ints|of objects|0|null`. A comparison of longs, floats or doubles (`lcmp`, `fcmp<l|g>`, `dcmp<l|g>` then a jump) isn't named.

The hooks at a call take `Rgct.construct(owner, descriptor)` (8.22): before the constructor's `invokespecial` (the `new`, its `dup` and its arguments made), and after it (the object made, left on the stack); `super(...)` and `this(...)` aren't news. A `new` is paired with its constructor's call in the code's order (nested news included).

OPWGB 1.6:
- `method = "*"` (also `"L<owner>;*"`): every method of the target with code, constructors and `<clinit>` left out, that has the point (a constant of `@ModifyConstant`, a call or field of `INVOKE`/`FIELD`); a wildcard without the game: refused.
- `@Slice` (by the `@At`'s `slice` id, `""` by default) of an `INVOKE`, `FIELD`, `NEW` or `CONSTANT` point, with the game: the points from the first match of `from` (`HEAD`, absent: the method's start) to the last of `to` (`TAIL`/`RETURN`: the last return; absent: the end), both included, each as its encore among all the method's; the `@At`'s `ordinal` counts within the slice. A slice of `@ModifyConstant`, of another point, or whose bounds aren't found: refused.
- `shift = BY` on an `@Inject` at `INVOKE` or `FIELD`, with the game: `by` instructions after (negative: before) the point, labels, line numbers and locals' scopes not counted; there, before what RGCT names (a call, a field, a constant, a load of a named local), else right after the instruction before it (a call, a field, a store); else refused.
- `@Inject` at a `NEW`: before its constructor's call (`interceptCall`, `shift` unset or `BEFORE`: the constructor's arguments made already, where Mixin's lands before them), after it (`AFTER`: `interceptAfterCall`). A bare `NEW` takes the one constructor of the class the method calls; none or several: refused.
- An expression coming to a comparison (8.23): under `@ModifyExpressionValue` and `@WrapOperation` (call kind `compare`, name the operator as the expression writes it, descriptor as above); under another injection, refused; a comparison of longs, floats or doubles, or of objects with `<`, `>`, `<=`, `>=`: refused.
- `Iface.super.m()` in a mixin method: the graft interface extends every interface the mixin implements, the game's too, so the call stays an interface super call there; a mixin method overriding an inherited default of the game's interface no longer conflicts with it.

### 8.27 Fabric API's own modules; grafts onto interfaces (since 1.29.1)

With Embroidery in `mods/`, a Fabric API module (`fabric-<name>-v<n>`) a jar carries inside is let out when none of its classes under `net/fabricmc/fabric/api/` is Embroidery's, and it isn't registry sync, Indigo, data generation, crash report info or the API base (OPWGB 1.7, `Nested.borrowed`); `fabric-api` itself in `mods/` is only what it carries. These modules are translated first, the translator's class loader holding OPWGB's, Embroidery's and every module's jar; one that can't be is left out with a warning naming its first reason, and the rest translated again without it, until none is left out. The other Fabric mods are translated with the modules left in sight. A translation's cache key holds a hash of the modules in sight.

`ClassTarget.graftAsIs(String iface, ClassLoader loader)`: the graft by its binary name, its class file (and its superinterfaces', for the abstract methods it needs) read from `loader`; no class is loaded. OPWGB grafts this way, so a graft extending a game interface (8.26) doesn't load it while mods transform. A graft onto an interface: one with no slots (default methods only) becomes the interface's superinterface; any other: `IllegalStateException` when the interface loads. OPWGB grafts an interface mixin with default methods (and none abstract) too.

### 8.28 Fabric API's content registries (Miracle Embroidery 0.6, since 1.31.0)

Fabric API for 26.3 and newer keeps two content registries (`FlammableBlockRegistry`, `OxidizableBlocksRegistry`) and moved the rest into the game's data: fuel and compost are item components (`DefaultItemComponentEvents`), tool uses block transformers (`BlockTransformerHelper`). Embroidery stands in for them on MiracleToolChain's Sacraments (9.17), each word written through a `Vicar` in the name of the mod whose code called: the first frame on the stack whose class isn't Embroidery's (`Mods.owner`). Fabric mods merge with each other and with Miracle mods by id, as the Sacraments merge everyone, and a disagreement names the two mods.

- The pattern (8.21): naming `registry/FlammableBlockRegistry` prepares `flammable`, `registry/OxidizableBlocksRegistry` `wax`, `item/v1/BlockTransformerHelper` the tools (`Vicar.prepare`); `item/v1/DefaultItemComponentEvents` adds a pass over the items' components (`Vicar.components`). The log's line says `content registries (<which>)` and `default item components`.
- `FlammableBlockRegistry` (and `Block2ObjectMap`, blocks and, since 0.7, tags of blocks): `getDefaultInstance()`; `getInstance(block)`: the same book for every `FireBlock` (the game's fire is the only one that asks), anything else `IllegalArgumentException` ("not a fire block", soul fire included, as in Fabric). `add(block, entry)` and `add(block, igniteOdds, burnOdds)`: the mod's word; `remove(block)`: its word of 0 and 0 (not flammable, overriding the game); `clear(block)`: its word taken back; `get(block)`: what stands of every mod's words, else the game's own (the fire's `igniteOdds` and `burnOdds` tables). `Entry(igniteOdds, burnOdds)`: a value (`equals`, `hashCode`). Nulls: `NullPointerException` naming the call.
- **Since 0.7** (with 1.32): the `TagKey<Block>` forms: `add(tag, entry)`, `add(tag, igniteOdds, burnOdds)`, `remove(tag)`, `clear(tag)`, and `registerStripping`, `registerTilling`, `registerFlattening` each `(TagKey, Block)` and `(TagKey, BlockState)`: words on the tag (9.17), so what's in it is what the data says at the time, a datapack's additions included. As in Fabric, a mod's word on a block beats its word on a tag holding it, and before the tags are bound (a mod's init) a tag holds nothing: `get` there gives the blocks' own words only.
- `OxidizableBlocksRegistry.registerWaxable(unwaxed, waxed)`: `Sacraments.wax` (nulls refused with Fabric's messages).
- `BlockTransformerHelper.registerStripping`, `registerTilling`, `registerFlattening`, each `(Block, Block)`, `(Block[], Block)`, `(Block, BlockState)` and `(Block[], BlockState)`: `strip`, `till`, `flatten` (Fabric's stripping copies the properties the two share, its tilling and flattening need air above and refuse the bottom face: the Sacraments' rules). A `BlockState` MUST be its block's default; another is refused: `<call>(..., <state>): Miracle Embroidery makes a block's default state, and this isn't <block>'s. Name the block, or its default state`. No blocks, or a null one: refused before any word is written.
- `DefaultItemComponentEvents.MODIFY`: each time the game builds the items' default components (9.17's hook), the event fires with a context whose `modify(predicate, consumer)` offers each item built, in the item registry's order, that the predicate accepts (the `Item`, `Collection` and `Consumer`/`BiConsumer` forms as Fabric's); listeners in the order registered, then the Sacraments, which have the last word on what they name.
- **Since 0.8** (with 1.33): `OxidizableBlocksRegistry.registerNextStage(less, more)`: `Sacraments.weather` (nulls refused with Fabric's message, `Oxidizable block cannot be null!`); `registerWeatheringCopperBlocks(collection)` (null: `copperBlocks cannot be null!`): each stage of `weathering()` into the next, and each pair of `zipUnwaxedWaxed` waxed, all in the name of the mod that called (the family calls back from the game's code, so the caller is found once, first). The pattern's `registry/OxidizableBlocksRegistry` prepares `wax` and `weather`.
- **Since 0.9** (with 1.34): the rest of `BlockTransformerHelper`. `register{Stripping,Tilling,Flattening}(BlockPredicate, BlockStateProvider)` make the transform Fabric's `BlockTransformerHelperImpl` makes: stripping `RuleBasedStateProvider.builder().ifTrueThenProvide(predicate, new CopyPropertiesProvider(Holder.direct(provider)))`, the sound `item.axe.strip`; tilling and flattening `ifTrueThenProvide(allOf(predicate, matchesTag(UP, #minecraft:air)), provider)`, the sounds `item.hoe.till` and `item.shovel.flatten`, `disallowedFaces` `[DOWN]`; all else the builder's default. The other forms come down to it as Fabric's do: a block, blocks or a tag become `matchesBlocks` or `matchesTag`, a block or a state `BlockStateProvider.of`. `registerAxe`, `registerHoe`, `registerShovel` take one `BlockTransformData`, or each of a `BlockTransformer`'s `transforms()`. Each goes to `Vicar.transform` in the calling mod's name (9.17). Nulls are refused naming the call (`BlockTransformerHelper.registerTilling(null, ...)`, `...: a null block`, `...: no blocks`, `BlockTransformerHelper.registerAxe(null)`).
- **Since 0.10** (with 1.35): `BlockTransformerEvents.MODIFY` (`EventFactory.create(Modify.class)`) and `ResourceSource` (`VANILLA`, `MOD`, `DATA_PACK`; `isBuiltIn()` true but for `DATA_PACK`). The pattern's `item/v1/BlockTransformerEvents` gives `Vicar.transformers` a pass (9.17) that calls `MODIFY`'s invoker with the transformer's key, its transforms (a mutable list: the game's, then the mods' for its tool), the source (`Vicar.Source`'s `GAME`, `MOD`, `DATA_PACK` as Fabric's `VANILLA`, `MOD`, `DATA_PACK`) and the registries being loaded as a `HolderGetter.Provider`.
- Not there yet, and refused by OPWGB with the signature (8.21): `LandPathTypeRegistry`, `VibrationFrequencyRegistry`, `VillagerInteractionRegistries`. Every public member Embroidery declares here is Fabric API 0.170.0's, descriptor and all (its self-test compares them).

### 8.29 Unnamed locals; method limbs on interfaces (since 1.40.0)

Locals a method's local variable table doesn't name are known from its stack map frames and named `#slot` (`#5`), no Java name: from a frame that has the slot up to the next frame or a store into it, less where the table names it. Hooks and wraps read and set them by that name; `Here.local(Class, n)` doesn't count them. A graft onto an interface may have method limbs (no fields): each is a default method calling the interface's own method with `invokeinterface`, private ones too. OPWGB's plan names an interface mixin's handlers as a class mixin's (`modid$Mixin$name`), and its shadows of methods the target declares become limbs of that name; an inherited one is still refused. `Rgct.instanceOf`, `Rgct.classLiteral` and `Rgct.allocate` name an `instanceof`, a class constant and a `new` as points; a plan line `onto <graft>` hooks a method another mixin grafted, as Mixin merges every mixin before injecting.

`Rgct.constructorCall(owner, descriptor)` names a constructor's own `this(...)` or `super(...)` call: an invokespecial `<init>` in a constructor that no `new` made. It takes `modifyArg` (its hook can't see `this`, which isn't made yet) and the hooks after the call, which see `this`; before the call the hooks get no `this`. Other wraps and `redirect` refuse it. A `new`'s constructor call is still `Rgct.construct`; `Rgct.call(owner, "<init>", …)` is refused and points to these two. Graft limbs reach the class's own members, like Mixin's accessors: one limb name on two classes is two members, and one identical limb in two grafts of one class is one limb; fields and graft methods keep the rule of one name, one field. OPWGB registers every line of a plan on a scratch registry when translating (each mixin on its own, both sides), and reports what RGCT refuses as the handler's problem.

Merged methods. For each graft onto class T, a translated mixin's non-private instance method m (not a handler) that T does not declare keeps its name and descriptor in the graft and carries `@io.github.hronosin.miracle.rgct.Own` when (a) an interface the mixin implements declares m, or (b) T inherits m: a non-private instance method of a superclass of T, or any method of an interface of T or its superclasses. RGCT, for a graft read as it is (`graftAsIs`), adds to T for each such m that T does not declare a public method m whose body is `invokespecial Graft.m` on `this` and its arguments; T's own declaration, if present, is kept. If two grafts on T own the same m, the later registered one is used and a warning is logged. JVM selection (JVMS 5.4.6) then finds T.m before any superinterface default, as for Mixin's merged method; subclasses of T that declare m override it. A mixin method that T declares is an overwrite, and its graft method is always renamed `<prefix><Tag>$m`, so the handler, invoked virtually on the object, cannot reach T.m itself. A strict graft (a Miracle mod's own) with `@Own` is refused.

Interface mixins, as Mixin applies them. A handler of an interface mixin, private in the mod (javac lets an interface have private methods), is made public in the graft as a class mixin's is, since handlers are reached by a public lookup. A static `@Shadow` of an interface mixin calls the target's static method (also through a method reference). An interface mixin that declares no method but extends the mod's own interfaces is grafted, so the target and every class implementing it take those interfaces (Lithium's `ContainerMixin` gives every `Container` its inventory interfaces).

Inner classes. A class mixin's inner class that isn't a mixin itself (an anonymous iterator, say) takes the graft's type where it named the mixin's, as Mixin retargets a mixin's inner classes to its target: its outer object is the game's object. One that reaches the mixin's instance members through it reaches them through the graft since 1.46 (8.46); one whose mixin has more than one target is reported as not yet.

Early loads. The loader lists, per class loader's caller, the game's classes (`net.minecraft.`, `com.mojang.` less `com.mojang.logging.`) loaded before the patches were in that no mod targets, and says so naming them, as information since 1.44 (8.40); one that a mod targets is still refused.

### 8.30 Compiled in: `replaceBody`, `wrapCompiled` (since 1.41.0)

`MethodTarget.replaceBody(owner, name, descriptor, onSelf)` replaces the code of the method (which needs its descriptor, and is not a constructor or `<clinit>`) with one call: `invokeinterface` (or `invokevirtual` when `owner`'s class file, read without loading it, is not an interface's) of `owner.name descriptor` on `this` when `onSelf`, else `invokestatic`; its arguments are the method's, each reference cast when the types differ, and its result is returned, cast likewise. The descriptor must match the method's kind for kind (count, primitive kinds, return), checked at registration. The body is replaced before every other patch of the class, so hooks, wraps and redirects of other mods apply to the new body, and a hook at a call the old body made finds no such call. Two bodies for one method at one priority are an `RgctConflictException`; otherwise the higher priority's is kept, and the other one is logged as losing. `onSelf` on a static method fails when the class is transformed. A body whose method the class lacks is logged, as for other patches.

`MethodTarget.wrapCompiled(call, wrapper, owner, name, descriptor, onSelf)` registers a wrap of `call` (`wrapper` a `Redirect.WrapCall<n>` or `WrapDo<n>`) with a direct form. At a call site where it is the only layer, no `redirect` replaces the call, and the call is a method call (not a `new`, field, element, constant, comparison, lambda made, `instanceof` or `this(...)`/`super(...)`), and the direct form fits: the call instruction is replaced by a call of `owner.name descriptor`, whose parameters are the call's values (receiver first) followed by the first k of the method's arguments, read from their slots at the call. When `onSelf`, the values go through new locals so that `this` goes below them. That requires an instance method, past its constructor's `this(...)`/`super(...)`. Otherwise the wrap is a layer like any other, `wrapper` its function. The report shows `compiled in as owner.name` for a wrap with a direct form. OPWGB registers an `@Overwrite` as `replaceBody` and a `@Redirect` without `@Local`s or `@Share`s as `wrapCompiled`.

### 8.31 Screens' keyboard and mouse, messages, recipe sync (Miracle Embroidery 0.16)

Fabric API's `ScreenKeyboardEvents` and `ScreenMouseEvents` (fabric-screen-api-v1), its message module whole (fabric-message-api-v1, listed in `modules.txt`), and its recipe sync (fabric-recipe-api-v1's `sync` packages, `FabricRecipeAccess`, `FabricRecipeManager`; not its custom ingredients). Every public member is Fabric API 0.170.0's (the self-test's lists); the hooks are where Fabric's mixins are, the same in 26.3 and 26.4.1.

- *Screens.* A screen's events are made each time it's initialized (`Screen.init(II)` and `resize`, before `BEFORE_INIT`), the keyboard's and the mouse's with the rest; the static getters refuse a null screen (`Screen cannot be null`). Around the `KeyboardHandler`'s calls of `keyPressed`, `keyReleased` (in `keyPress`) and `charTyped`, and the `MouseHandler`'s of `mouseClicked` and `mouseReleased` (in `onButton`), `mouseDragged` (in `handleAccumulatedMovement`) and `mouseScrolled` (in `onScroll`): if the screen isn't null and has events, its `Allow*` are asked (the first no stops; then the input is consumed: the screen isn't called, the answer is `true`), then `Before*`; then the screen; then `After*` on that same screen: the keyboard's told, the mouse's each given `consumed` so far and its answer ORed in (`result |= after(..., result | consumed)`). A screen never initialized has no events and is just called (Fabric throws). `ScreenEvents.remove` fires after `Screen.removed()` in `Gui.setScreen` and in `Minecraft.exitWorldAndClose`; `beforeTick`/`afterTick` go to the screen remembered before the tick (Fabric's `tickingScreen`), the loading screen's ticks in `doWorldLoad` included. The pattern's `client/screen/v1/ScreenKeyboardEvents` and `ScreenMouseEvents` turn on the screens' hooks too; the log says `screens' keys`, `screens' mouse`.
- *Messages received* (`client/message/v1/ClientReceiveMessageEvents`): `ChatListener.showMessageToPlayer`, before each `Hud.getChat()` call (the first with the local `decoratedMessage`, the second with `bound.decorate(filteredContent)`), and `handleDisguisedChatMessage`'s lambda first thing (`bound.decorate(message)`, no signed message, no sender): `ALLOW_CHAT` (all asked) then `CHAT`, or `CHAT_CANCELED` and the method returns `false`. `handleSystemMessage` (overlay `false`) and `handleOverlay` (`true`), first thing: `ALLOW_GAME` (all asked), `MODIFY_GAME` (chained; the message handled is its result), `GAME`; or `GAME_CANCELED` and nothing more. Around `Hud.setTitle`/`setSubtitle` in `ClientPacketListener.setTitleText`/`setSubtitleText`: allow, modify, tell, set as modified; or the cancelled event and no set. Before `Hud.clearTitles` in `handleTitlesClear`: `CLEAR_TITLES(resetTimes)`.
- *Messages sent* (`ClientSendMessageEvents`): `ClientPacketListener.sendChat` and `sendCommand` first thing: `ALLOW_*` (the first no stops), `MODIFY_*` (chained, sent as changed), the event; or `*_CANCELED` and nothing is sent. A client command (`ClientCommands`) may be taken before or after these, as in Fabric, where the two mixins' order is unspecified.
- *The server* (`message/v1/ServerMessageEvents`, `ServerMessageDecoratorEvent`): `PlayerList.broadcastChatMessage(message, player, bound)`, first: `ALLOW_CHAT_MESSAGE` (the first no stops the broadcast) then `CHAT_MESSAGE`; `broadcastSystemMessage(message, function, overlay)`: `ALLOW_GAME_MESSAGE(server, message, overlay)`/`GAME_MESSAGE`; `broadcastChatMessage(message, source, bound)`: `ALLOW_COMMAND_MESSAGE`/`COMMAND_MESSAGE`, then, when the source is a player, the chat pair as well. `MinecraftServer.getChatDecorator()` answers the event's invoker: the phases `fabric:content`, the default, `fabric:styling`, each decorator given the one before's result; a null result throws `chat decorator <class> returned null`.
- *Recipe sync* (Embroidery's `Swatches`), on Fabric's wire. `RecipeSynchronization.synchronizeRecipeSerializer(s)` (nulls refused with Fabric's messages) adds `s` to the synced serializers, and the first time registers the payloads (configuration, to the server: `fabric:recipe_sync/supported_serializers`, a set of ids, at most 8192; play, to the client: `fabric:recipe_sync`, a list of entries, each the serializer's id, a count, then each recipe's key and the serializer's `streamCodec()` encoding) and a `SYNC_DATA_PACK_CONTENTS` listener in phase `fabric:recipe_sync`, ordered after the default. A client, at the end of `ClientConfigurationPacketListenerImpl.handleSelectKnownPacks`, sends the ids of the synced serializers, if any. The server keeps, per connection, those it knows (`ServerCommonPacketListenerImpl.handleCustomPayload` while configuring). The listener sends a player the recipes of those serializers, the server's recipe order, one entry per serializer with recipes; a connection that said nothing (the game's client) or would get nothing gets no packet. Reading an entry of a serializer the client doesn't sync throws `SkipPacketDecoderException` (`Tried syncing unsupported packet serializer '<id>'!`). The client puts every entry's recipes together sorted by id, keeps them with its recipe container (and with the next one, as `handleUpdateRecipes` replaces it), and fires `ClientRecipeSynchronizedEvent` on its thread.
- `SynchronizedRecipes` as Fabric's: by type and by key in the order given; `getAllMatches` empty for an empty input, else the type's recipes that match; `getFirstMatch` with a key or a holder tries that recipe first; `get(type, key)` only a recipe of that type. `FabricRecipeAccess.getSynchronizedRecipes()` (injected into `RecipeAccess`): on the server's `RecipeManager` all its recipes, on the client's container those synced, else none; `FabricRecipeManager.getAllMatches`/`getAllOfType` ask the manager's `RecipeMap`.
- The pattern: the screens' as above; `client/message/v1/ClientReceiveMessageEvents` (`messages received`), `ClientSendMessageEvents` (`messages sent`), `message/v1/ServerMessageEvents` (`server messages`), `ServerMessageDecoratorEvent` (`chat decorators`); any of `RecipeSynchronization`, `SynchronizedRecipes`, `ClientRecipeSynchronizedEvent`, `FabricRecipeAccess`, `FabricRecipeManager` (`recipe sync`) turns on the payloads (8.21's networking) and the datapack sync hooks.
- A real Fabric client or server on the other end: 8.39. Not yet: custom ingredients.
### 8.32 Fluid rendering, blocks' tints, the submit records (Miracle Embroidery 0.16)

**Fluid rendering** (`client.render.fluid.v1`, whole: `fabric-rendering-fluids-v1`). `FluidRenderingRegistry.get(fluid)` is the fluid's handler, else one default handler shared by every fluid; `getOverride` the registered one or null. `register(fluid, model, handler)` keeps both; `register(fluid, model)` registers the default handler. Nulls are refused in Fabric's words (`fluid cannot be null`, `model cannot be null`, `renderer cannot be null`). `isBlockTransparent(block)`: as set by `setBlockTransparency`, else a `HalfTransparentBlock` or a `LeavesBlock`. When a translated mod names anything under `client/render/fluid/v1/`:

- At the head of `FluidRenderer.tesselate(level, pos, output, blockState, fluidState)`, the fluid's handler draws through `renderFluid(renderer, pos, level, output, blockState, fluidState)`, and the game's code is skipped. `FluidRenderHandler.renderFluid` by default draws as the game does: the game's `tesselate` runs, its head left alone for that call. `FluidRendering.render(renderer, handler, …, defaultRenderer)` calls the handler with `defaultRenderer` as its default for the call (`DefaultRenderer.render`, by default, the game's). Fabric does this with scoped values, and so does Embroidery.
- The game's `instanceof HalfTransparentBlock` in `tesselate` (the block beside the fluid shows the overlay) asks `isBlockTransparent`.
- `FluidStateModelSet.bake` is wrapped whole, as Fabric's `@WrapMethod` does it. What the method returns, other mods' hooks inside it included, becomes an unmodifiable identity copy holding the registered models too, each baked once with the game's baker (one model registered for two fluids is baked once). MiracleToolChain's created fluids (`Fountain`, a return hook inside the wrap) stay in the map, so a renderer that reads it (the game's, Sodium's) draws them. A second return value set beside Fountain's would be an RGCT conflict (two values at one priority). Created fluids are not registered as handlers, just as Fabric doesn't register its own.

**Blocks' tints** (`client.rendering.v1`). `BlockColorRegistry.register(List<BlockTintSource>, Block...)` gives the blocks the game's tint sources: waiting until the game's first `BlockColors` is made (`createDefault` returns), then straight to it. `register(BlockTintsFactory, Block...)` gives them a factory. A block can't have both: the second is refused in Fabric's words (`A dynamic block color factory for the block %s has already been registered…`, `A static block color provider for the block: %s has already been registered…`). `getFactory(state)` is the block's factory, else null. When a mod names `BlockColorRegistry`, in `ModelBlockRenderer.computeTintColor`, once the renderer has a block's tint sources (after it sets `tintSourcesInitialized`): a block with none but a factory has the factory collect its tints, and one null source per tint, so the game takes each tint as given. The renderer's `tintSources` and `computedTintValues` are opened by sesame (`embroidery/widen.txt` for the build).

**The submit records** (`client.renderer.v1.render.submit`): `ExtendedBlockModelSubmit` and `ExtendedItemSubmit` as Fabric's records, each a `TranslucentSubmit` of its own feature type (`FeatureRendererType.create("Extended Block Model")`, `"Extended Item"`), distance to the camera from the block's middle and from the item's origin. Applique hands emitted quads to the game as its own (8.24), so Embroidery never submits them. A renderer that registers feature renderers for their types (Sodium does) has them. Not yet: `FabricOrderedSubmitNodeCollector`.

Both 26.3 and 26.4: the hooks are the same. 26.4's `FluidRenderer.Output` is `put(layer, …, quad, …)` where 26.3's is `getBuilder(layer)`, and the handlers pass it on as it is.

### 8.33 Items, convention tags, packet contexts (Miracle Embroidery 0.16)

Three modules of Fabric API 0.170.0 are whole (their every public member, descriptor and all, checked by the self-test against `test-fixtures/fabric-api-members.txt`): `fabric-item-api-v1`, `fabric-convention-tags-v2`, and of `fabric-networking-api-v1` the packet contexts (`networking/v1/context`). The interfaces Fabric API injects (`FabricItem`, `FabricItemStack`, `FabricTooltipFlag`, `FabricComponentMapBuilder`, `FabricTagKey`, `PacketContextProvider`) are implemented on the game's classes (8.21's `implement`) when a mod calls one of their members or names their package; their defaults are Fabric's, and the game asks them where Fabric's mixins make it ask.

- Enchanting. `FabricItem.canBeEnchantedWith(stack, enchantment, context)`: `PRIMARY` asks `Enchantment.isPrimaryItem`, `ACCEPTABLE` `Enchantment.isSupportedItem`. `FabricItemStack.canBeEnchantedWith` first asks `EnchantmentEvents.ALLOW_ENCHANTING` (the first listener's `TRUE` or `FALSE` decides, `DEFAULT` asks the next), then the item. The game asks it, `ACCEPTABLE`, in the anvil (`AnvilMenu.createResult`), `/enchant` (`EnchantCommand.enchant`) and `enchant_randomly` (`EnchantRandomlyFunction`), and `PRIMARY` at the table (`EnchantmentHelper.getAvailableEnchantmentResults`).
- `EnchantmentEvents.MODIFY` and `MODIFY_WITH_LOOKUP`: each enchantment a registry load reads (`ResourceManagerRegistryLoadTask`) is offered to `MODIFY`, then `MODIFY_WITH_LOOKUP`, as an `Enchantment.Builder` of it, with its source (`VANILLA` for the game's own data, `MOD` for a mod's jar, `DATA_PACK` otherwise) and the load's lookup; only one a listener changed through the builder is rebuilt (description, definition, exclusive set and the builder's effects), the rest stay the very objects read.
- `getCreatorNamespace`: an item's registry namespace; for a potion, a thrown potion or a tipped arrow with a potion, the potion's; for an enchanted book with exactly one stored enchantment, the enchantment's. `getCraftingRemainder`: the item's own; the game takes it in crafting (`CraftingRecipe.defaultCraftingReminder`), the furnace's fuel and the brewing stand's ingredient.
- `Item.Properties` extras (`equipmentSlot`, `customDamage`, `modelId`, `itemId`, `modifyComponent(s)`): the slot and the damage handler go with the properties to the item made from them (`LivingEntity.getEquipmentSlotForItem`, `ItemStack.hurtAndBreak`). `FabricItem.allowContinuingBlockBreaking` is asked when the client compares its breaking target (`MultiPlayerGameMode`), `allowComponentsUpdateAnimation` when the hands' items change (`FirstPersonHandsAndItems.tick`), a fishing rod's `FishingRodItem` check goes by class (`FishingHook.shouldStopFishing`), and `ItemClickBehaviorCallback` (the first non-`PASS` decides) at `AbstractContainerMenu.tryItemClickBehaviourOverride`.
- Tooltips. `ItemTooltipCallback` hears every tooltip the client makes, after the game's lines. `ItemComponentTooltipProviderRegistry`: a component added first, last, before or after another (the game's, or one added before) is shown there, once per tooltip, the game's order read from `ItemStack.addDetailsToTooltip`; the attribute lines stand for `ATTRIBUTE_MODIFIERS`. Nulls are refused with Fabric's messages (`componentType`, `getter`, `anchor`). `FabricTooltipFlag.shouldDisplayAllInformation()`: false.
- `FabricComponentMapBuilder` on `DataComponentMap.Builder`: `get`, `contains`, `getOrCreate`, `getOrDefault`, `getOrEmpty` read the builder's map; a null value: `Cannot insert null values to component map builder`.
- Convention tags v2: every `Conventional*Tags` key (`c:` tags of the nine registries), `TagUtil`, and Fabric's data (the tags' contents) and English names, carried in Embroidery's jar and shown as its pack (MiracleToolChain's `Scripture.reveal`) when a mod names the package or `FabricTagKey` (or, since 1.46, when a translated mod depends on `fabric-api` or `fabric-convention-tags-v2` in its fabric.mod.json: under Fabric the pack is there then, and a mod may name a `c:` tag only as data, as Veinminer's config names `#c:ores`). The data is Fabric API 0.170.0's (for 26.4.1) with every entry naming the game's (`minecraft:…`, `#minecraft:…`) made optional (`"required": false`): on another game version a missing one is skipped instead of failing the load (26.3 has no ice caves, and a biome tag naming one stops every world loading). On 26.4.1 every one is there, so the tags hold what Fabric's do. `FabricTagKey.getTranslationKey()`: `tag.<registry>.<namespace>.<path>`, the registry's namespace left out when it's `minecraft`, `/` as `.`; `getName()`: that, translated, with `#<id>` as the fallback.
- Packet contexts. One `PacketContext` per `Connection`, holding `CONNECTION` from the start; the login sets `SERVER_INSTANCE`, `REGISTRY_ACCESS` and `GAME_PROFILE` on the server, the client `GAME_PROFILE` when the login finishes and `REGISTRY_ACCESS` when the configuration does. `getPacketContext()` on a connection, a packet listener, a player: the connection's (a holder's connection found by its field). While a connection's packets are encoded or decoded its context is in scope (`PacketContext.get()`, `orElseThrow()`); `runWithContext`, `runWithoutContext` and their `supply` forms bind it (a `ScopedValue`, as Fabric's). The play contexts' `packetContext()` default to the player's connection's. Messages as Fabric's: `PacketContext is required, but it wasn't set up!`, `... but it was disabled!`, `Packet Context is missing the '<key>' value!`; anything else asked for one: `UnsupportedOperationException("Implemented via mixin")`.

### 8.34 The brand, ASM, the registries before Fabric mods start (since 1.42.0)

**The brand.** The loader replaces the bodies of `ClientBrandRetriever.getClientModName` and `MinecraftServer.getServerModName` (RGCT's `replaceBody`, under the id `miracle`, before any mod's `transform()`) with one returning `miracle`, or `-Dmiracle.brand`'s value. Only on classes the game has: a dedicated server has no client's. When OPWGB runs a Fabric mod, a call to either from the packages of the mods it translated returns `fabric` instead (an `everywhere` macro), as under Fabric. The title screen's version line (`TitleScreen.extractRenderState`, the game's `WorldVersion.name()` wrapped; not on an obfuscated game) reads `<version> · MiracleLoader <version>`, then `· <what>` for each `Mods.alongside(what)`, in the order said; OPWGB says `FabricMC via OPWGB`. With only these patches, the startup report says no mod patched anything.

**ASM.** `opwgb.jar` carries OW2 ASM 9.10.1 (asm, asm-tree, asm-analysis, asm-commons, asm-util), unchanged but for their manifests and module descriptors, with its license at `META-INF/opwgb/ASM-LICENSE.txt`: a Fabric mod may use ASM, as Fabric's loader gives it. The build fetches the jars once from Maven Central into `<MIRACLE_HOME>/asm/9.10.1`, checks each against its SHA-256 every build, and uses none that doesn't match; with `MIRACLE_OFFLINE=1`, only the cache.

**The registries.** With a Fabric mod translated, the game's built-in registries get their contents (the game's own entries) before the Fabric mods start and are frozen after, as Fabric API does: each value is bound as it's registered (`MappedRegistry.register`) and every registry's tags bound to empty once the contents are made. On a client the mods start in the game client's constructor, and the freeze and its checks follow them there; on a server they start between the contents and the freeze.

### 8.35 Screens whole: their drawing and their widgets

Fabric API's `fabric-screen-api-v1` is whole (63 members, listed in `modules.txt`, so `isModLoaded("fabric-screen-api-v1")` answers true): with 8.31's keyboard and mouse, `ScreenEvents`' drawing, init, ticks and removal and `Screens`, each where Fabric API 0.170.0's mixins have it (read from its jar), on 26.3 and 26.4.1 (26.4's drawing listeners have no mouse and delta, as Fabric's for 26.4; a fallback).

- *Drawing.* `beforeExtract` and `afterExtract` wrap the `Gui`'s call of its screen's `extractRenderStateWithTooltipAndSubtitles` (in `Gui.extractRenderState`), and only that one: the loading overlay, which draws the screen behind it, has neither. Inside `Screen.extractRenderStateWithTooltipAndSubtitles`, `afterBackground` follows the call of `extractBackground`, `afterForeground` the call of `extractRenderState`, except for an `AbstractContainerScreen`: its `afterForeground` follows the call of `extractContents` in `AbstractContainerScreen.extractRenderState` (before the carried item), and in `AbstractRecipeBookScreen.extractRenderState` (which doesn't call the container's) the call of `RecipeBookComponent.extractRenderState`. A frame of a screen is so before, background, foreground, after, the foreground once; under the loading overlay, background and foreground only.
- *Screens.* `getWidgets(screen)` is one list per screen until it's initialized again (Fabric's `ButtonList`, done the same way): the `AbstractWidget`s among what the screen draws, in order. `add(i, w)` first takes `w` out if it's there (an index past its old place moves down one), refuses an index past the end (`Index: i, Size: n`), then appends `w` to what's drawn, narrated and listened to, or inserts it before the widget at `i` in each (at the end of a list that hasn't that widget); `set` puts the new widget in the old one's place in each list that has it; `remove` takes it out of all. On 26.4, whose screens tick their `Updatable`s, those lists follow too. `getMinecraft` is the screen's own `minecraft`, `getFont` its font. The getters of `ScreenEvents` and `Screens` refuse a null screen (`Screen cannot be null`).
- A screen never initialized, or the game's null, has no events: it's drawn and ticked without them (Fabric throws).
- The self-test checks the order and the screen of each drawing event, the container screen's foreground told once, `getWidgets`' lists, and the hooks' places in the game's own code: it has RGCT weave the game's `Gui`, `Screen`, `LoadingOverlay`, `AbstractContainerScreen` and `AbstractRecipeBookScreen` with the hooks as baked for that game (26.3's, or 26.4.1's variant) and reads where they landed.

### 8.36 Enum constants, wraps past nine values, other Fabric mods' classes (since 1.43.0)

**Enum constants.** `rgct.target(enum).enumConstant(name, constructor, arguments)` adds a constant to an enum as it loads: made in its static initializer, just before the initializer stores the values array, with the constructor named (its descriptor starts `(Ljava/lang/String;I`, the name and ordinal, which RGCT gives), its other arguments from `arguments`, a `Supplier<Object[]>` asked then (boxed values, unboxed for the constructor). Its ordinal comes after the enum's own constants, in the order added; `values()` and `valueOf` include it; the field is `public static final`, an enum constant's. A name the enum already has is left out with a warning. `enumConstant(name)` alone adds only the field, for a constant another mod's call makes. The startup report says `<enum> adds` for it; `miracle.lock` pins it.

OPWGB translates Mixin's enum mixins this way (Iris's `MixinGpuFormat`): an enum mixin's constants become the target's, each made with the constructor its static initializer calls, the arguments worked out there (constants and the like; not another of its constants, a branch, or the mixin's own class) in a method of the mixin's class. A class tweaker's `extend-enum <class> <NAME>` (only under a `classTweaker` header, as Fabric reads it) adds the field when no mixin makes it.

**Wraps past nine values.** `Redirect.CallMany`, `DoMany`, `WrapCallMany`, `WrapDoMany`: a wrap of a call, or of a whole method, of any number of values, the wrapper getting them in one `Object[]` (the object first, unless static) and an original taking them the same way. `MethodTarget.wrapMany(call, wrapper)`, `wrapManyVoid`, `wrapMethodMany`, `wrapMethodManyVoid`. OPWGB uses them for `@ModifyArgs`, `@WrapOperation`, `@Redirect` and `@WrapMethod` of more than nine values.

**More of Mixin, as Mixin reads it.** `@ModifyReturnValue`'s handler may take the target method's first arguments after the value (Mixin's captured target arguments). `@At("INVOKE")` at a call the method makes only as `super.method(...)` is RGCT's `superCall`. `@At("FIELD")` with no opcode, at a field the method only writes, is at the write (Mixin's any access). A field's first value may be made with the object (`new Inner(this)`, an inner class). An `@Accessor` named like a method of the class's own that isn't public takes its place, as Mixin merges its accessor over it; a setter of a final field the mod's access widener makes `mutable` sets it (the widener opens the class before the grafts).

**Other Fabric mods' classes.** The translator sees the classes of the other Fabric mods in `mods/` and of the libraries they nest, after the game's: a mixin into another mod's class (Iris's into Sodium's) is translated against it and applied as that class loads, as under Mixin; without that mod there, it stays out with a word (since 1.44.0 Mixin's own, 8.38). A translation notes what it found in which other jar and what it looked for in vain (`<key>.sees.txt` beside it in `.miracle/translated`); it's made again when one of those jars changes or goes, or a class it missed is there now. Mixin's, MixinExtras' and Fabric's own classes are always OPWGB's, whatever another jar nests.

### 8.37 CTOR_HEAD, "*" with constructors, Fabric Loader's own mods (since 1.43.0)

**CTOR_HEAD.** OPWGB translates Mixin's `@At("CTOR_HEAD")` of an `@Inject` as Mixin 0.8.7's `ConstructorHead` finds it. In a method that isn't a constructor, it is the head. In a constructor, `args = "enforce=POST_DELEGATE"` is right after the constructor's own `super(...)` or `this(...)`; the default is right after the last call in the constructor of a constructor of the class itself or of its superclass (Mixin's initialiser point: that is `super(...)` or `this(...)` unless the body makes one of them with a `new`), else after `super(...)`/`this(...)`. The object is made there, and its field initialisers and body haven't run. Mixin's further step, after the stores to fields a mixin initialises, makes no difference here: such fields are eggs (8.18), hatched at their first read. `enforce=PRE_BODY` (after the field initialisers, which Mixin finds by line numbers): since 1.44.0 (8.38). Mixin reads `unsafe` as true when an `@At` read from a class file doesn't give it, so `CTOR_HEAD` needs no `unsafe = true`.

**Calls of more than nine values** (ImmediatelyFast's map atlas wraps a blit of thirteen) go through `wrapMany` (8.36); there's no upper limit.

**Method `"*"`.** A wildcard target takes every method of the class with code, constructors and the static initializer included, as Mixin's `TargetSelectors` does; a handler that isn't static takes none of the static ones. Before 1.43 OPWGB left constructors out, so ImmediatelyFast's `@ModifyConstant(method = "*")` changed the font atlas's size where its glyphs are placed but not where it's made, and text came out garbled.

**Fabric Loader's own mods.** `FabricLoader.getModContainer` and `getAllMods` have the three mods Fabric Loader makes up itself, as its `MinecraftGameProvider` and `ModDiscoverer` make them: `minecraft` (named `Minecraft`, the game's version, type `builtin`, no description, rooted at the game's jar), `java` (named as `java.vm.name`, `java.specification.version` without a leading `1.`, type `builtin`, rooted at `java.home`) and `fabricloader` (Fabric Loader 0.20.1's own `fabric.mod.json`: `Fabric Loader`, 0.20.1, "The base mod loader.", by FabricMC, Apache-2.0, type `fabric`, rooted at OPWGB's jar; its icon, `assets/fabricloader/icon.png` there, since 1.47.2 is OPWGB's own drawing, a sealed scroll, not Fabric's). A loaded mod of the same id comes first. Jade names a vanilla block's mod by the first: "Minecraft", as under Fabric.

### 8.38 PRE_BODY, @WrapMethod with @Share, invokers over the class's own, absent mods (since 1.44.0)

Each as Fabric Loader 0.20.1 with Mixin 0.17.5 (Mixin 0.8.7) and MixinExtras 0.5.5 do it, checked with a probe mod on a real Fabric client and read from their class files.

**CTOR_HEAD with `enforce=PRE_BODY`.** As Mixin's `Constructor.findFirstBodyInsn`: the range of lines is from the line of the constructor's first `INVOKESPECIAL <init>` (its `super(...)` or `this(...)`) to the line of its `RETURN`, or to the first line alone when a field is stored after the return's line number (a constructor with no body); the point is the first instruction, past that call, after a line number in that range. An `@Inject` there is an `interceptCall` (or after-call) of the point RGCT names at that instruction (`Expressions.shifted`), or right after `super(...)`/`this(...)` when the body starts there. A constructor with no call of a constructor, or with nothing after its field initialisers by its line numbers (where Mixin fails too), or a point RGCT names nothing at, is refused, saying so. The DEFAULT of a constructor that makes a new one of its own class after its `this(...)` is after that new's constructor call (8.37), as under Mixin; the fixture tests it.

**`@WrapMethod` with `@Share`.** As MixinExtras' `WrapMethodApplicatorExtension`: wrappers of one method are applied in the order declared, each around what's there, so the last declared is outermost (RGCT's first registered is outermost: OPWGB registers them in reverse). A share a wrapper declares and no outer wrapper has is made fresh when that wrapper is entered; the inner wrappers and the injections into the body see the same one, for each call of `original` (OPWGB passes the wrapper's frame of shares to the call of the original: `Shares.pass`/`passed`, the body's frame taking it as it starts). A share only the body's injections have is fresh each call of the body. A recursive method's every call has its own. Plan line `wrap ... method ...` ends with the wrapper's sugar (the shares) where it had `-`. A `@Local` in a `@WrapMethod` is refused, as MixinExtras refuses it (an excess parameter).

**An @Invoker (or @Accessor) named as the class's own method.** Mixin merges the mixin's method over the class's: an invoker of a private method named as itself then calls itself, and so does the class's every call of it (a `StackOverflowError` when called, on Fabric too). RGCT does the same: a limb of a graft named and typed as a method the class declares (not inherited, not `up`) takes its place, with a warning (`RGCT: <mod>'s graft <Interface> on <class> has a limb <name><descriptor> named like the class's own method: it takes its place, as Mixin merges an invoker over it[, and calls itself ...]`), where it was refused (`... which the class already has`). `miracle exhume` marks it `ok*`.

**A mixin into a class of a mod that isn't there.** Mixin, preparing the mixin (`MixinInfo.getTargetClass`, after the config's plugin's `shouldApplyMixin`): a `@Pseudo` mixin's is skipped silently (debug); else if the config is `"required": true` and its compatibility is 0.17.4 or later (Fabric Loader decorates each config with it from the lowest Fabric Loader version the mod's `depends` on `fabricloader` (or `fabric-loader`) lets in: 0.19.4 on), an error, `@Mixin target <class> was not found <config>:<Mixin> from mod <id>`, and the game stops (`Mixin prepare for mod <id> failed preparing <Mixin> in <config>: InvalidMixinException ...`); else that line as a warning, and the game goes on. OPWGB's plan says it: `absent <mixin> <side> <target> <config> <strict 0|1>`, for a class mixin, an accessor mixin or an enum mixin whose target isn't the game's, isn't Fabric API's (`net/fabricmc/`, Miracle Embroidery's) and isn't in the mod or another mod in sight (8.36); in the game it's said as Mixin says it, `[OPWGB/WARN]` or `[OPWGB/ERROR]` and a `MiracleFailure`, when the mixin's side is the game's and the config's plugin takes it. An accessor mixin's graft no longer goes onto a class that isn't there (it did, with RGCT's "no such class" warning). The class looked for is still noted in `.sees.txt`, so the mod comes back translated with it when that mod is put in.

### 8.39 Fabric's handshake: a real Fabric server or client on the other end

Before, Embroidery's networking said what each side hears only once the game started (`minecraft:register` at join), while Fabric API (fabric-networking-api-v1 6.4.11, javap'd) settles it while the player configures: a Fabric server with our client never sent the recipe sync (it asks `ServerPlayNetworking.canSend(player, fabric:recipe_sync)` as the datapacks are synced at join, before our `minecraft:register` came) and our client warned `Unknown custom packet payload: minecraft:register`; our server with a Fabric client never got the serializers it reads (the client asks `ClientConfigurationNetworking.canSend` first). JEI then showed its fallback, the client's own recipes. Now Embroidery speaks Fabric's handshake (`Basting`), wherever its payloads are stitched in (8.21's networking; the recipe sync turns them on):

- *The server* (`ServerConfigurationPacketListenerImpl.startConfiguration`, first thing): the first time, it sends `minecraft:register` with the configuration channels it hears (`c:register`, `c:version`, and `fabric:recipe_sync/supported_serializers` with the recipe sync), then a ping `0xFAB71C`, and holds the configuration back. A `minecraft:register` from the client (a Fabric client answers with its own) or any pong while it waits (the game's client) lets it go on: `startConfiguration` again, from where the answer came, as Fabric's `ServerConfigurationNetworkAddon` does; asked again while it waits, it throws `IllegalStateException`. Going on, the handshake's tasks go first in the queue: `c:version` if the client hears it, and then `c:register` if it hears that too. `c:version` sends the versions spoken (`[1]`, a VarInt array); the client's answer agrees on the highest both speak (none: `server does not support any requested versions from client`). `c:register` sends `(version, "play", the server's play receivers)`; the client's answer (`play`) is what it hears once the game starts, kept for its connection; a version other than agreed is refused (`Negotiated common packet version: %d but received packet with version: %d`). Each task is done once answered (the game's `ConfigurationTask.tick`). The handshake's payloads are handled where they arrive (`ServerCommonPacketListenerImpl.handleCustomPayload`, first thing), as Fabric's configuration handlers are.
- *The client* (`ClientConfigurationPacketListenerImpl.handleCustomPayload`, first thing): the server's first `minecraft:register` is answered with ours (`c:register`, `c:version`); `c:version` with the highest version both speak (none: `Client does not support any requested versions from server`); `c:register` `play` is kept as what the server hears once the game starts and answered with our play receivers (`configuration`: kept, answered with our configuration channels); before a version is agreed: `Not yet negotiated common packet version`. `minecraft:unregister` takes ids away, in both phases and on both sides.
- *Once the game starts*, each side's `getSendable`/`canSend` begin with what the other said in `c:register` (the play listener's constructor takes it from the connection; the client forgets the last server's), and each `minecraft:register` adds to it (it used to replace it). At join each side still sends `minecraft:register` with its receivers, its connection's own included, as Fabric does.
- *The recipe sync* now asks as Fabric's does: the client sends the serializers it reads only if the server said it hears `fabric:recipe_sync/supported_serializers`; the server sends recipes only to a client that said it hears `fabric:recipe_sync`. Its channels are wired before either side says what it hears, even if no mod has asked yet.
- On the wire, as Fabric's: `minecraft:register` is the ids in ASCII with a zero byte between (reading skips empty names and what isn't an id; at most 8192 names of 128 characters, else `Channel identifier is too long`, `Too many channel identifiers`, `Channel registration payload is too large`); `c:version` a VarInt array (at most 128); `c:register` a VarInt version, the phase as a string, then the ids counted (at most 8192).

Checked with real Fabric (Loader 0.20.1, Fabric API 0.170.0) on 26.4.1, JEI 32.5.0.18 on both sides and a probe mod printing what each side hears at join and later, a payload each way, the recipes synced (by serializer) and JEI's state: a Fabric server with our client, our server with a Fabric client, and ours with ours print what Fabric with Fabric prints (2107 recipes synced, JEI's synced recipes, no fallback; no warning about channels). A client with no mods at all joins our server by its pong, and our client joins a server with none.

### 8.40 Quiet where Mixin is quiet; ImmediatelyFast's map atlas (since 1.44.0)

**Early loads, said.** The game's classes a mod's `transform()` loads that nobody patches (8.29) are said as information (`[Miracle] <who> loaded N of the game's classes before the patches were in (...): nobody patches them, so nothing is lost.`), no longer as a warning. The usual cause is the JVM's verifier, not the mod: checking a call that passes a mod's class as an interface of the game's loads that interface. ImmediatelyFast's mixin plugin does it (`onLoad` runs `ImmediatelyFast.earlyInit`, and verifying that class loads `PreparableReloadListener` for `registerReloadListener(SignTextCache)`); it does on Fabric too, where Mixin says nothing. Only a patch on such a class loses anything, and that is still refused at start, naming both mods.

**An abstract mixin's interfaces, partly.** A mixin class that is abstract may implement an interface without declaring all of its methods; Mixin then gives the target the interface and nothing for those, without a word (Iris's `MixinBufferBuilder` leaves `overrideBlock`, `restoreBlock` and `ignoreMidBlock` of its `BlockSensitiveBufferBuilder` to nobody, under Fabric as here). OPWGB puts those methods (name + descriptor; the interfaces' abstract methods, however far up, that the mixin doesn't declare at all) on the graft as `@LeftAbstract` (`io.github.hronosin.miracle.rgct.LeftAbstract`, for `graftAsIs` grafts), and RGCT doesn't warn that the class lacks them. A method the mixin does declare (as its own, or as an abstract `@Shadow`) that the class ends up without is still warned about.

**Several target methods, one without the point.** An injection that lands in more than one method (`name*`, every overload of a name, or several selectors; `"*"` did this since 1.43) leaves out, when translating with the game, the methods whose code doesn't have its `INVOKE` or `FIELD` target (or `@ModifyConstant`'s constant), as long as one does: Mixin's `require` counts what's injected in all of them (`InjectionInfo.postInject`, "expected N invocation(s) but M succeeded. Scanned K target(s)"), so a target without the point says nothing there either. Iris's `submitCube*` matches both of `AbstractEndPortalRenderer`'s `submitCube`, one of which makes the call it wraps. If none has it, they all stay, and RGCT warns of each, as before.

**ImmediatelyFast's map atlas** (its maps' textures packed into shared atlases, the maps drawn with the atlas's coordinates: in the world through `MapRenderer.submit`, in screens through `GuiGraphicsExtractor.map`) was checked on a real 26.4.1 client against the real Fabric (Loader 0.20.1, Fabric API 0.170.0) with a bench mod: two maps of known patterns, one in an item frame, one in hand, then a cartography table's screen with one in it; three screenshots each side. With ImmediatelyFast 1.18.0 they are the same as on Fabric, pixel for pixel (a few pixels of sky aside), and the same as without ImmediatelyFast. Either of its two coordinate hooks taken out (a throwaway build) changes them: the map in the cartography table shrinks to a corner of the atlas, or the maps in the world draw the whole atlas.

### 8.41 State machines: the Rosary and its Beads (since 1.45.0)

**The core** (`Rosary`, alias `StateMachines`; no game in it, checked by SelfTest). `Rosary.machine(name, subjectClass, initial, eventClass)` (or `Rosary.<T, S, E>machine(name, initial)`) makes a `Rosary.Machine<T, S, E>`; names are one machine's each (a second is refused), `namespace:path` for the game's bindings. States and events are any objects (`equals` tells them apart); the states are those mentioned, the initial first, then in the order first mentioned, and each must print differently (`String.valueOf`), as saving and syncing tell them by name. The description: `on(from, event)`, `onAny(event)`, `after(state, ticks)` (1 or more; or a `ToLongFunction` of the subject, asked each tick), each finished by `to(state)` or (not timers) `stay()`, with `when(guard)` (all must allow) and `doing(hook)`; `within(parent, children...)` (one parent each, no circles); `onEnter`, `onExit`, `whileIn`, `onMove`; `keptBy(keeper)`. The machine is sealed at its first subject or the first binding that reads it; describing after that is refused, naming the call.

- *Subjects.* `of(subject)` makes the instance the first time (by `equals`), entering the initial state (`Kind.START`), or, if the machine's `Keeper` recalls a `Memory` for it, resuming there (`Kind.RESUME`); `peek`, `has`, `forget` (no hooks), `subjects()` and `tickAll()`/`tickAll(keep)` in the order subjects appeared (`keep` refusing forgets first). `Instance`: `state()` (the innermost), `ticks()`, `ticksIn(s)` (-1 when not in it), `isIn(s)` (the state or one around it), `fire(e)`, `tick()`, `set(s)` (`Kind.FORCED`; a state the machine doesn't know is refused, listing those it does), `memory()`, `restore(memory)`.
- *An event:* the current state's moves on it, then each state around it outwards, then `onAny`'s, in the order declared; the first whose guards allow is taken; none: `false`, nothing runs.
- *A tick:* every level's time +1; `whileIn` hooks outermost first, each with its level's ticks; events they fired; then timers, innermost level first, the first due (`ticks >= n`) whose guards allow; at most one timed move a tick.
- *A move* from the state the move is declared on (the source) to the target: the states kept are those the source and target share, unless the target is the source or around it (then it's left and entered again). Leaving runs `onExit` innermost first up to the kept ones, then the move's `doing`, then the state changes (entered levels' time 0, kept ones' goes on), then `onEnter` outermost first, then `onMove`, then the bindings' watchers. `stay()` runs `doing` only. A `Move` carries from (null at START and RESUME), event (null unless EVENT), to, kind and the instance.
- *Order and threads.* An instance is locked while it works; an event, `set` or `restore` from its own hooks is queued and handled after the move under way (run to completion); more than 1000 in a row: `IllegalStateException` (hooks firing into each other in a circle). `tick()` from its own hooks is refused. A hook, guard or ticks function that throws becomes a `Rosary.Fault`: `<machine> <subject>: onEnter(b) on a -> b on x threw <exception> (now in <state>)`.
- *Memory*: `state@ticks[,ticks of each state around it, outwards]`; a resumed state the machine doesn't know any more starts over in the initial one, with a warning.
- `-Dmiracle.rosary=trace` (`-Dmiracle.statemachines=trace`): every move, forgetting, refused guard and event that moved nothing, in the log.

**The bindings** (`Beads`, alias `MachineBindings`; each read by the Prophecy, which installs only what's used, in the library's name: `state machines (entities, key, ...)` in the startup report). Machines they touch need a `namespace:path` name and the subject class they work on (else refused, saying how).

- `entities(m)` (subjects: an `Entity` class), `blockEntities(m)` (a `BlockEntity` class), `levels(m)` (a `Level` class), `everyTick(m)` (anything): at the end of each server tick (`MinecraftServer.tickServer`, at return), in the order bound, every loaded entity of the class (`ServerLevel.getAllEntities`), every block entity that turned up (`LevelChunk.setBlockEntity`: placed, made, or loaded with its chunk) and every level gets an instance, and the machine's subjects are ticked; removed entities and block entities, and levels no longer the server's, are forgotten (a saved machine's memory of them waits as long as the old object is about: a dead player is removed before it respawns). A machine is ticked one way (twice: refused). At the server's stop (`stopServer`, at return, after the world is saved), their game subjects are forgotten.
- `saved(m)` (an entity or block entity class): the machine's `Keeper`. Saving an entity (`Entity.saveWithoutId`) or block entity (`saveWithoutMetadata`, `saveCustomOnly`) writes `miracle_states: {<machine>: "<memory>"}` from the instance, or the memory still waiting for one; loading (`Entity.load`, `loadWithComponents`, `loadCustomOnly`) keeps it for the instance to come (into one already there, `restore`). An entity copied to another dimension goes through save and load; a respawning player (`ServerPlayer.restoreFrom`) gets the old one's. A block entity's chunk is marked to be saved (`Level.blockEntityChanged`, without `setChanged`'s neighbour updates) on each move and every 100 ticks. Unreadable: a warning, and it starts over.
- `sync(m)` (an entity or block entity class): each tick, for each subject, the players in its level within its entity type's tracking range (block entities: the view distance) who weren't told its instance's latest version (every move counts, starting and resuming too) get `<machine>, entity id or block position, memory` on `miracle-toolchain:beads`; players come near or joining are told at once. `glimpse(m, entity or block entity)`: on a client, the last word, its ticks running on with the level's time if the machine is ticked; on the server, the instance itself; null if nothing is known. `onGlimpse(m, listener)`: on a client, each word as it comes, with the entity or block entity if the client has it.
- `query(being, m, name)`: syncs `m` and adds the being's queries `<name>` (the state's place in `states()`), `<name>_time` (seconds) and `<name>_<state>` (1 while in it or a state inside it), the state's name lowercase, other characters as `_`.
- `key(m, name, key, event[, player -> subject])`: a `Gestures` key whose press sends `<machine>#<name>` up the same channel; the server fires `event` at the player's subject (the player, if the machine's subjects are players: else refused without a way from the player). A name the server doesn't know: a warning, once.

**Telepathy on 26.4.** `ServerGamePacketListenerImpl.handleCustomPayload` now hands the packet to the server's thread itself, and runs again there; the library's hook judged each batch twice, and the Inquisition took the second for a replay (`sent batch #1 where #2 was due`, dropped, or the player kicked under `inquisition = "kick"`). The second run, on the server's thread, is now left alone.

Checked on real 26.3 and 26.4.1 dedicated servers with an offscreen client joining (a bench mod): a player's buff fired by a key pressed on the client, timed through its states and seen by the client as it moves; the client, joining after a sculpted being's mood had moved twice (states inside states) and a furnace's lamp once, sees both, and the being's controller moves on `q.mood_furious`; levels and a machine of strings ticked; after a restart, the player (logged out mid-buff) resumes where it was, then carries it through dying and respawning, and the being and the furnace resume too.

### 8.42 A mod's own data: `Sacristy` (`ModData`) and `Phylactery` (`Attachments`) (since 1.45.0)

**Books.** `Sacristy.world(name)` and `Sacristy.instance(name)` (the name defaults to `data`) give the calling mod's `Sacristy.Book`, which is a `Page` with a file behind it. World books are `<world>/miracle/<mod id>/<name>.txt` (`MinecraftServer#getWorldPath(LevelResource.ROOT)`, taken at the head of `MinecraftServer#loadLevel()V`); instance books are `<miracle.dataDir>/<mod id>/<name>.txt`, `miracle.dataDir` defaulting to `miracle-data` in the working folder, the game folder. One `Book` object per file while its world (or the game) lasts. `world()` needs foresight (the Prophecy sees any call on `Sacristy` or `ModData`: "world data") and a world loaded in this process (`Sacristy.hasWorld()`); otherwise it throws, saying which. `instance()` works any time, `transform()` included. A book is read when first asked for: in practice once its world is loading or later.

**Saving.** Every book that changed is written at the return of `MinecraftServer#saveAllChunks(ZZZ)Z` (autosave, `/save-all`, the save while stopping), at the return of `MinecraftServer#stopServer()V` (after which the world's books are dropped), by `Book.save()` and `Sacristy.saveAll()`, and, for instance books, by a shutdown hook. "Changed" is a change count against the one last written: putting a value equal to the one there (bytes by content, doubles by bits, pages deeply) isn't a change. `Book.keep(key, save, load)` gives a mod's own object a page in the book: `load` gets a copy of what's there (or an empty page) at once, `save` fills a fresh page at every save, and the book changes only when that page differs from what's in it (an empty one removes the key). A failed write at a game save is logged once per change count and retried at the next.

**The format.** UTF-8. First line `miracle-data 1`, then comment lines (`#`), then entries, one per line: `<type> <key> = <value>`; last line `end`. Types: `int`, `long`, `double` (Java's `Double.toString`: `NaN`, `Infinity`, `-0.0` included; no hex, no suffixes), `boolean` (`true`/`false`), `string` (in double quotes, escapes `\" \\ \n \r \t \uXXXX`; other control characters, U+2028/9 and lone surrogates are written as `\uXXXX`), `bytes` (base64 in quotes), `strings` (`["a", "b"]`), `page` (`{`, entries, `}`, written over several lines, indented two spaces per level; an empty page isn't written). Keys: 1 to 128 of `A-Z a-z 0-9 _ . : / + -`. A key appears once per page. `;` may also end an entry. A parse error names the file and the line. Limits: 1,048,576 characters per string (and bytes per value), 65,536 strings per list, pages 16 deep, 16 MiB per file (a book that would be bigger isn't written: `save()` throws, the file keeps what it had).

**Pages.** Typed getters, with and without a fallback; reading a value of another type throws `IllegalStateException`: `'<key>' in <book> > <page>... is a string ("<the first 40 characters>"), not an int`; a missing one without a fallback: `Expected an int at '<key>' in <where>, but there's nothing there`. `page(key)` is live (made empty if missing); `of(UUID)` is `page(uuid.toString())`; `putPage` copies; `getBytes` and `copy()` copy; `getStrings` is unmodifiable. One lock per page tree (a book and the pages in it), so every method is safe from any thread.

**Writing safely.** `<name>.txt.tmp` is written (in two halves, with the self-test's fault hook between), `FileChannel.force(true)`; then `<name>.txt` is moved to `<name>.txt.bak` and the `.tmp` to `<name>.txt` (each `ATOMIC_MOVE` with `REPLACE_EXISTING`, a plain replacing move where atomic isn't supported); then the folder is forced where the system allows. Reading: the file if it reads whole (it starts with the header and ends with `end`); a file that doesn't (cut short, not UTF-8, not a plain file, over 16 MiB, nonsense) is moved to `<name>.txt.broken-<millis>` and the `.bak` read instead; neither readable starts empty, both files kept. No file but a whole `.tmp` (a cut between the two moves): the `.tmp` is the newest whole save and is read; otherwise the `.bak`. Each of these is a warning in the log, `MiracleToolChain: <book>: <what happened>.`, and a book read from anything but its file is written again at the next save. A leftover `.tmp` beside a good file is deleted.

**Staying in the folder.** Mod ids must match `[a-z][a-z0-9_-]{1,63}` and are the caller's (the first stack frame outside the library, as for `Commandments.mine()`): a mod can't name another's folder. Book names: up to 200 characters, up to 8 `/`-separated parts, each `[a-z0-9_-][a-z0-9_.-]{0,63}` not ending in a dot (so no `.`, `..`, hidden files, absolute paths, drive letters or backslashes); the resolved path must still be under `<base>/<mod id>`. Before reading and before each write, every existing part from `<base>` down to the file (`miracle/<mod id>/...`, the file, its `.tmp` and `.bak`) must not be a symbolic link, and the file's folder's real path must be under the base's real path (junctions). The world folder itself may be a link (worlds on another disk).

**Attachments.** `Phylactery.ofInt|ofLong|ofDouble|ofBoolean|ofString(name, fallback)`, `ofBytes|ofStrings|ofPage(name)` (empty fallbacks) and `of(name, fallback, write, read)` (a value of the mod's own type, to and from a `Page`) make a `Phylactery.Attachment<T>` with id `<caller's mod id>:<name>` (`[a-z0-9_][a-z0-9_./-]{0,63}`; an id made twice throws). Settings: `saved()`, `synced()` (everyone who sees the holder), `syncedToOwner()` (the player wearing it only), `copied(Copy)` (`NEVER`, `UNLESS_DIED` (the default), `ALWAYS`), `keptOnDeath()` (= `ALWAYS`). Values: `get`, `has`, `set` (`null` removes), `update` (atomic under the holder's lock), `remove`, on a holder passed as `Object`: an `Entity`, `BlockEntity`, `LevelChunk` or `Level`, anything else refused. (An `Object` parameter because a mod's class that passes a `ServerPlayer` to an `Entity` parameter makes the verifier load both while it checks that class, at startup when it's the entrypoint, before the library's patches.) Bytes and pages are copied in and out; values of other types are taken as fixed. Using an attachment when the Prophecy saw none in any mod (any call on `Phylactery`, `Attachments` or `Phylactery$Attachment`: "attachments") throws, saying so.

**Where they're worn.** Per holder by identity, weakly (an entity is `equals` to any with its network id, and a respawned player is a new entity with the old one's id). Entities and block entities: their own maps. Chunks: by level and chunk position (so a chunk's values outlive its unloading). Levels: per level object.

**Saved.** `saved()` values of entities go into the entity's saved data as one string, key `miracle_attachments`, the entries in the book format (no header), at the return of `Entity#saveWithoutId(ValueOutput)`, and are read at the return of `Entity#load(ValueInput)` (players' data included). Block entities: at the return of `BlockEntity#saveWithFullMetadata(ValueOutput)` (what chunks save; not the update tag, not the picked-block item) and of `BlockEntity#loadWithComponents(ValueInput)`; setting a saved value on a placed block entity on the server calls `setChanged()`. Chunks and levels: a world book per mod with saved attachments, `attachments/<dimension namespace>/<dimension path>`, with pages `level` and `chunks` (`<chunk x>/<chunk z>` each), kept by `Book.keep`: read when the level's values are first used, written at every save. Values whose attachment isn't there (a mod removed, or a value that won't read as its type, which is logged) are kept as read and written back.

**Copied.** At the return of `Entity#restoreFrom(Entity)` (a non-player entity changing dimension: the game made a new one and loaded it from the old one's data) and of `ServerPlayer#restoreFrom(ServerPlayer, boolean)` (a respawn: the boolean false after death, true on the way back from the End): the new holder's values for attachments here are replaced by the old one's that go along: `ALWAYS` always, `UNLESS_DIED` unless the old one died, `NEVER` never. Values of attachments not here always go along.

**Shown.** `synced()`/`syncedToOwner()` values set on the server mark the holder; at the return of `MinecraftServer#tickServer`, each marked holder's shown values go, whole (what's absent was removed), over Telepathy on the library's channel `miracle-toolchain:phylactery`: an entity's to the players in its level within its type's client tracking range, and a player's own (with `syncedToOwner()` ones) to that player; a block entity's and a chunk's to `ChunkMap#getPlayers(pos, false)`; a level's to its players. Who comes later: at the return of `ServerEntity#addPairing(ServerPlayer)` the entity's, at the return of `PlayerList#sendLevelInfo(ServerPlayer, ServerLevel)` (a join, a respawn, a dimension change) the player's own and the level's, at the return of `PlayerChunkSender#sendChunk` the chunk's and its block entities'. Each message is the holder (entity id; or the dimension and the packed position) and the values in the book format. A client replaces the synced values it had for the holder with what came (its own values of unsynced attachments stay; unknown ids are ignored); a message for an entity or block entity the client doesn't have yet waits, the latest per holder, for up to 100 client ticks (the server often says them in the tick it makes the holder, which reaches the client in the next). Values set on a client stay there. A client makes a new player of its own at a respawn or a change of dimension; until the server's message of that tick arrives, that player shows the fallbacks. `-Dmiracle.attachments=trace` logs each message sent, and on the client what had to wait.

**Checked** by the self-test (`data:` and `attachments:` lines: the format both ways, wrong types, limits, path escapes and links, dirty tracking, keepers, a cut mid-write and between the moves, a cut-short file, the rules of keeping, showing and copying), and on real 26.3 and 26.4.1 games by a bench mod: a single-player world made, values put in world and instance books and on a player (four rules), a chest, cows, the overworld and its chunks; the client seeing each synced value (the chest's after waiting a tick); a cow to the Nether keeping its name (a new entity); the player killed (kept-on-death kept, the others gone) and respawned, sent to the Nether and back (the client's view following); then the world opened again in a new game: books, every saved value and the chest's, the cow's and the chunk's back, unsaved ones gone, the client seeing them. A dedicated server of each version, restarted: books, level, chunk, block entity and entity values back. A client of each version on a dedicated server, over the network: the same view, death and travel included.

### 8.43 Ties between sets, settled (since 1.45.0)

A *tie* is two or more different values `set` on one value at the same, highest, priority: in RGCT's layers (a return value, an argument, a `cancel` with a value), in the library's Blessings (9.5), which are RGCT's layers, and in Event Horizon's Penrose (9.15). Before 1.45 a tie was always a conflict. Since 1.45 one rule set, `io.github.hronosin.miracle.api.Ties`, settles more of them, the same way in all three, in this order:

1. **Strength.** A set has one of three strengths: `suggest` (taken only if nobody sets, at any priority: when any mod sets, every suggestion is left out before priorities are compared), `set`, and `insist` (wins a tie at its priority over plain sets). Two insists that disagree still conflict: no yield or merge settles them, only the player's pick (4).
2. **Yielding.** In a tie, a mod steps out if it yields to another mod in it: it said `yieldTo(other)` (RGCT's `Rgct.yieldTo`, mod-wide, during `transform()`; a Penrose touch's `yieldTo`, for its sets), or the other depends on it (`depends`, directly or through others: the dependent goes after it, so its word stands). If everyone would step out (a circle), nobody does. When those left agree, the tie is settled; otherwise 3 and 4 go on among them.
3. **A merge** the value declares (`Ties.Merge`): `MAX`, `MIN`, `MEAN` for numbers, `ANY`, `ALL` for flags, `UNION` for lists or sets. Penrose's owner picks it for a value (`Number.merge`, `Choice.merge`); the library picks it for each Blessing (9.5); RGCT's hooks give one with their set (`setReturnValue(value, merge)`, `setArg(i, value, merge)`, `suggestReturnValue(value, merge)`, `suggestArg(i, value, merge)`), and it counts when every set in the tie gives the same one. `MEAN` sums the values smallest first, each mod's once, and gives the values' own type when they share one (an `int` rounded); `UNION` takes every element once, in the order of the mods' ids. Values that don't fit the merge (a string under `MAX`) settle nothing.
4. **The player.** A tie nothing above settles is written to `config/miracle/ties.toml` (under `miracle.configDir` when set), once, with every value. Each tie is two keys in the TOML subset (3.4): `tie-<n>`, the value and who tied (`<where> | <mod>, <mod>`), and `pick-<n>`, empty. The comments above them say who set what. The mod id the player writes in `pick-<n>` settles that tie from the next start on (the file is read once per start). A tie among other mods, or more of them, is another tie. A pick that isn't one of the tie's mods counts for nothing, and the conflict says so. A file that can't be read is said once; no pick in it counts and nothing is written to it.

What a tie with none of these is stays what it was: RGCT stops the game with `RgctConflictException` naming the mods (its message now ends saying where the player picks), and Penrose keeps the base (logged once, and in `conflicts`). Where nothing new is declared, the outcome is exactly the 1.44 one.

Every settled tie is said once in the log, `[Miracle] Ties: <where>: settled by <rule>: <who said what>; <why>.` (rules: `a set over a suggestion`, `insist`, `yield`, `merge <max|min|mean|any|all|union>`, `the player`); `Ties.report()` lists them, then the ties still open, and `/horizon ties` (Event Horizon's Telescope) shows that list. Penrose's `explain` (and `/horizon why`) has the line among its steps. At startup, RGCT's possible-conflict warning (8.4, phase 3) becomes information when yields alone settle it (`...; a tie between them is settled by yield: 'a' yields to 'b' (an insist would still come first).`).

Whatever the load order, the outcome is the same: every step works on sets of words sorted by mod id, never in the order hooks ran or layers were made. What counts of one mod is as for `set` before, whatever the strength: in Penrose its last word at a priority, in RGCT each hook's last.

| where | suggest | insist | yield | merge | the player |
|---|---|---|---|---|---|
| RGCT | `ctx.suggestReturnValue(v)`, `ctx.suggestArg(i, v)` | `ctx.insistReturnValue(v)`, `ctx.insistArg(i, v)` | `rgct.yieldTo("other")`; `depends` | `ctx.setReturnValue(v, Ties.Merge.MAX)` (every set in the tie) | `ties.toml` |
| Blessings | `Blessings.jumpPower().suggest(x)` | `.insist(x)` | `rgct.yieldTo("other")`; `depends` | the library's, per value (9.5) | `ties.toml` |
| Penrose | `touch(id).suggest(x)` | `touch(id).insist(x)` | `touch(id).yieldTo("other")`, `rgct.yieldTo`; `depends` | `number(id, base).merge(Ties.Merge.MAX)` | `ties.toml` |

RGCT's startup scan (8.4) counts `suggest...` and `insist...` as `sets return` / `sets args`, so `miracle.lock` lines don't change.


**Dice and blows** (since 1.45.0). Two more merges: `HURT`, for damage, as the game takes two blows inside an entity's invulnerability frames (the second deals only what goes past the first, so the bigger is taken); `DICE`, one of the tied values picked by a `SplittableRandom` seeded with the start's seed XOR the hash of where the tie is and its distinct values (sorted as shown): not who said which, never the load order. The seed is `-Dmiracle.ties.seed` (a plain name already), else a fresh one per start, said in each dice line (`settled by dice: ...; the dice (seed N) gave '<mod>''s <value>`). `Rgct#diceOnTies()` (`Ties.diceOnTies`): after the player's pick, a tie that nothing else settles is rolled for when every mod in it asked for dice (not two insists: those still conflict); otherwise it's the conflict, as before. Blessings' library merges are `HURT` (fall damage, damage taken) and `DICE` (jump power, movement speed), no longer the kinder to the player.
### 8.44 Language adapters, and Kotlin mods (since 1.46.0)

**Language adapters.** A Fabric mod's entrypoint may name the adapter that makes it (`{"value": "...", "adapter": "kotlin"}`), and a mod may bring adapters (`"languageAdapters": {"kotlin": "net.fabricmc.language.kotlin.KotlinAdapter"}`, Fabric Language Kotlin's). OPWGB takes them as Fabric Loader 0.20.1 does (javap of `FabricLoaderImpl.setupLanguageAdapters`, `EntrypointStorage`, `DefaultLanguageAdapter`), for any adapter, Kotlin's being one:

- The translator writes the adapter as the entry line's fourth field (`entry client dev.isxander.zoomify.fabric.ZoomifyBootstrap kotlin`); `"default"`, or none, writes the three-field line as before.
- At run time (`io.github.hronosin.miracle.opwgb.run.Adapters`), the first time one is needed: `"default"` (Fabric's own) and every mod's `languageAdapters`, each class loaded from the game's class loader and made once with its no-argument constructor. A key two mods bring stops the game (`Duplicate language adapter key: <key>! (...)`); one that can't be made too (`Failed to instantiate language adapter: <key>`).
- Before the first entrypoint is made (the first translated mod's `onLaunch`, every mod's `transform()` done), each entrypoint's adapter must be there, as Fabric checks while it sets the mods up: else the game stops with Fabric's words, `Could not find adapter '<key>' (mod <id>!)`, and what to do (`put Fabric Language Kotlin into mods/` for `kotlin`).
- An entrypoint of an adapter is its `create(ModContainer, value, type)`: once for each entrypoint (mod, key, value) and type asked, kept, as Fabric's `NewEntry` keeps them; a `LanguageAdapterException` becomes Fabric's `EntrypointException` from `getEntrypoints`, or stops the game for `preLaunch`, `main` and the side's.
- `LanguageAdapter.getDefault()` is OPWGB's way of making an entrypoint (8.20: a class's instance, one per class and mod; `Class::field`; `Class::method`): Fabric Language Kotlin's adapter hands it `Class::member` of a class that isn't a Kotlin `object`.
- `getEntrypointContainers(key, type)` makes nothing (Fabric's `EntrypointContainerImpl`): each container makes its entrypoint when its `getEntrypoint()` is first called, and that call throws an `EntrypointException` if it can't be made. A mod that lists every mod's containers for a key and takes only some (its own, say) makes only those. Before, all were made in that call: listing the `client` containers as `Object` with libIPN in, whose `client` entrypoint is a function (`org.anti_ad.mc.common.LibIPNKt::init`), stopped the game, because a function is made only as an interface. `getEntrypoints(key, type)` makes them all, as Fabric does: the first that can't be made is thrown after the rest are tried, with the others' failures suppressed in it. `Class::method` asked as a type that isn't an interface is Fabric's `Cannot proxy method <value> to non-interface type <type>!`, raised before the methods are looked up, as Fabric does (it was the JDK's `not a public interface`).
- Checked on a real 26.4.1 client against Fabric (Loader 0.20.1, Fabric API 0.170.0), with Fabric Language Kotlin: Inventory Profiles Next 2.3.9 with libIPN 6.10.0 starts (the `client` containers listed as `Object` no longer stop it), draws its buttons on a chest's screen and sorts the chest (the cursor over it) into the same stacks, slot for slot; Veinminer 2.14.1, its key held, breaks a vein of six iron ore for one mined, as on Fabric, once Embroidery brings the convention tags for a mod depending on `fabric-api` (8.33): before, `#c:ores` was empty, Veinminer dropped it from its one group (`Invalid block entry in config: #c:ores`) and mined one block.
- New stand-ins: `net.fabricmc.loader.api.LanguageAdapter` (with `getDefault()`), `LanguageAdapterException`; and, so that Fabric Language Kotlin's old adapter class loads as under Fabric, schema 0's deprecated `net.fabricmc.loader.language.LanguageAdapter` (its `Options`, `Options.Builder`, `MissingSuperclassBehavior`) and `LanguageAdapterException`. OPWGB runs no mods of schema 0: nothing asks that one.
- `miracle exhume` says, for a mod whose entrypoints name an adapter, `language adapter <key>: <mod>'s (here)` when one of the jars given (or nested in them) brings it, else that none does and the game would stop.

**Fabric Language Kotlin** (1.14.4+kotlin.2.5.0) then runs as the library mod it is: translated (nothing to change in it), its jars let out as Fabric lets them out (kotlin-stdlib, -jdk7, -jdk8, kotlin-reflect, kotlinx-coroutines core and jdk8, serialization core, json and cbor, datetime, io core and bytestring, atomicfu: Fabric mods of their own, made by Loom, ids `org_jetbrains_kotlin_kotlin-stdlib` and so on, translated as such), all on the one class path the game and mods share. A mod depending on `fabric-language-kotlin` finds it; `KotlinAdapter` makes a Kotlin `object` its `INSTANCE`, a class a new one (kotlin-reflect's `createInstance`), `Object::property` the property's value and `Object::function` the function as the type, and hands `Class::member` of a plain class to the default adapter.

**Kotlin's bytecode** is a JVM class like Java's to the translator, and none of what kotlinc adds tripped it in Zoomify 2.17.2, Veinminer 2.14.1, Fabric Language Kotlin, Inventory Profiles Next 2.3.9, libIPN 6.10.0 or Fzzy Config 0.7.7: their mixins are Java, and their Kotlin classes (objects and companions, `$default` and `$lambda$` methods, `@JvmStatic` bridges, `$WhenMappings`, `access$...$cp`) are left as they are. Two things a Kotlin mod's mixins met that weren't Kotlin's:

- *A mixin's constructors* (Inventory Profiles Next's `MixinContainerScreen` has two, as kotlinc makes a class with default arguments): Mixin takes its fields' first values from the first constructor with line numbers (`MixinTargetContext.getConstructor`; the others it warns of), and from none when none has them (a jar stripped of line numbers). The translator does the same; before, two constructors were refused.
- *An expression read back through a `dup` a jump's stack lands on* (javac's `int b = (a = c ? x : (f = y));`, Controlify's code): the reading loses the stack at the jump, as it already did elsewhere, instead of stopping exhume and the translator on a null.

The test fixtures are hand-written Java shaped as kotlinc makes Kotlin (no kotlinc here), checked against FLK's, Zoomify's, Veinminer's and Inventory Profiles Next's javap: `tests/fabric-lingo` (a language module: KotlinAdapter's ways without kotlin-reflect) and `tests/fabric-kotlish` (an `object` with a method and a property, a class with a companion, top-level functions and `$default`, a mixin of two constructors, an expression through that `dup`; the game's `net.minecraft.world.level.Still`).

### 8.45 Fabric API's permissions and data attachments, whole (since 1.46.0)

Two more Fabric API modules are whole in Embroidery (every public member of Fabric API 0.170.0's jar, checked by the self-test against `test-fixtures/fabric-api-members.txt`; behaviour taken from Fabric's classes with javap, never from memory).

**fabric-permission-api-v1** (57 members). `PermissionContextOwner` is injected into `Entity` and `CommandSourceStack` (and, on 26.4+, `ParseContext`), as Fabric's class tweaker does. Contexts: an entity's (`PLAYER` for a player, else `ENTITY`; its uuid, name, position, block position, level, the entity itself, its vanilla permission level), a command source's (taken from the entity it was made with, else `SYSTEM` and the nil uuid; every `with...` copy keeps its origin's type and uuid, at the return of the source's private 13-argument constructor and of each `with...` method), `PermissionContext.create(uuid, type, level)` (keys set by hand), `offlinePlayer(uuid|NameAndId, server)` (the server's stored level for the profile, then each `PREPARE_OFFLINE_PLAYER` listener's preparation, all awaited, applied in order) and `mutable()` (a copy whose own keys go over the context's; `null` hides one). A check asks `PermissionEvents.ON_REQUEST`: the first listener with a non-null answer gives it; with none, `checkPermission(id)` is `TriState.DEFAULT`, `checkPermission(id, boolean)` that boolean and `checkPermission(id, PermissionLevel)` whether the context's level is at least that one. `PermissionNode.of|ofInteger|ofString|ofCustom` check values' types with Fabric's messages. `PermissionPredicates.require...` give the game's command requirements: an owner is asked, anything else gets the fallback (the vanilla level's check where a level is given). On 26.4+: `ParseContext.of(CommandSourceStack|ServerPlayer)` carry the owner's context; a client's suggestion context is the local player's; `CommandBox`'s `canNodeRun`/`convertNodePermissionCheck` run Fabric's predicates instead of throwing, and other predicates are refused with Fabric's text (`Unsupported predicate: %s, use vanilla's PermissionProviderCheck or fabric's PermissionPredicates instead`).

**fabric-data-attachment-api-v1** (35 members) is a face over the library's `Phylactery` (8.42), as content registries are over the Sacraments: one machinery. Each `AttachmentType` is a Phylactery *stand-in* by the type's id: Phylactery holds the values (on the same holders, by identity, weakly), copies them to the new holders the game makes of old ones (`copyOnDeath()` = `Copy.ALWAYS`, else `UNLESS_DIED`; also a mob's conversion and a proto-chunk's `LevelChunk`), and shows synced ones to clients over its own channel, the bytes being the type's `StreamCodec` with the server's registries (read with the client connection's; Fabric's size check and message on arrival). Who sees a value is Phylactery's audience for the holder (an entity's watchers, a chunk's, a level's players, everyone for the world's) narrowed by the type's `AttachmentSyncPredicate` (`all`, `targetOnly`, `allButTarget`, or a mod's own). `AttachmentTarget` is injected into `Entity`, `BlockEntity`, `ChunkAccess` and `Level`, `GlobalAttachmentsProvider` into `MinecraftServer` and `Level` (a server level's is its server's; a client level's is its connection's). `setAttached` swaps the value, tells the target's `onAttachedSet` listeners (every set, the same value included), and if the value changed marks a block entity or chunk to be saved (Fabric's warning for a persistent value on an `EMPTY` chunk); on a client, values that arrive tell the listeners too. The defaults (`getAttachedOrThrow`, `OrSet`, `OrCreate`, `OrElse`, `OrGet`, `modifyAttached` (the old value), `removeAttached`) and the builder's checks are Fabric's, messages included.

**Saved as Fabric saves them**, so a world goes between Fabric and MiracleLoader as it is: the persistent values of an entity, a block entity and a chunk under `fabric:attachments` in its data (a map from type id to the value in the type's `Codec`; unknown and non-persistent ids skipped with Fabric's warning; what's read replaces all the target had), written beside `addAdditionalSaveData`, at the end of `BlockEntity#saveWithoutMetadata` and of `SerializableChunkData#copyOf`/`write`, read beside `readAdditionalSaveData`, at the end of `loadWithComponents` and of `SerializableChunkData#parse`/`read` (into the proto-chunk; an imposter's are its chunk's). A banner's update tag goes without them. A level's and the world's in Fabric's saved data `fabric:attachments` (`data/fabric/attachments.dat` of the dimension, and of the world), opened at the end of `ServerLevel`'s and `MinecraftServer`'s constructors; saved data with no data fixes (a `null` `DataFixTypes`) is read as it is, as fabric-object-builder-api-v1 does; an old world's `fabric_attachments.dat` moves with the game's `DimensionStorageFileFix`. A `/data` change of an entity or block entity is applied as sets (told, shown), as Fabric's data accessors do. Phylactery's own saving leaves stand-ins out.

**What Phylactery gained** (compatible): `Phylactery.standIn(id, show, read)` (an attachment of another API's, by its own id, saved by that API), `worn(holder)`, `Attachment#syncedTo(BiPredicate)`, `whenArrived(Arrival)`, `exchange(holder, value)` (sets, giving the old value), a server's (`MinecraftServer`) and a client connection's values (the world's), proto-chunks, and copying through a mob's conversion and a proto-chunk's promotion. Embroidery calls Phylactery, so the Prophecy installs attachments whenever Embroidery is present.

**Checked** by the self-test (`permissions:` and `attachments:` lines, run with Embroidery's classes as baked for the game: keys, contexts, nodes, predicates, both events, the builder's messages, the defaults, saving in Fabric's layout and reading it back, copying through a death, the sync predicates), and by a bench mod (`~/.cache/miracle-bench/agent-attach`) on a 26.4.1 dedicated server with a 26.4.1 client: values on a player (saved, synced to everyone, to the player only, to everyone but the player, unsynced), a chunk, a chest, the overworld and the world; the player killed and respawned; the client's view before and after, and a listener told of a change; a player's, a command source's and an offline player's permissions. MiracleLoader's lines equal real Fabric's (Loader 0.20.1, Fabric API 0.170.0), and on 26.3; a world made on Fabric, played on MiracleLoader, then on Fabric again gives at each step what a world played on Fabric only does.

Not done: syncing with a Fabric peer (our values go on Phylactery's channel, not Fabric's `fabric:attachment_sync_v1` with its accepted-attachments configuration task, so a Fabric server's values don't reach our client nor ours a Fabric client); a block entity's values set before it's placed aren't sent when it is; an entity's audience is Phylactery's (by tracking range), not the server's tracking list; Fabric's "registered too late" check.

### 8.46 Mixin's leftovers: owner.name targets, lambdas, inner classes, config plugins' reading, Indigo, invokers over public methods (since 1.46.0)

Each as Fabric Loader 0.20.1 with Mixin 0.17.5 (Mixin 0.8.7) and MixinExtras 0.5.5 do it, read from their class files and checked with a probe mod on a real Fabric client (the same lines on both).

**`@At` targets as `owner.name(desc)`.** As Mixin's `MemberInfo.parse`: the part before `(` (or `:` for a field) names the owner before its last `.` when it has one and no `;`, in slashes or dots (`net/minecraft/world/level/Rack.box(Ljava/lang/String;I)Ljava/lang/String;`); the reader takes it as `Lowner;name(desc)`. So do `@Definition`'s `method` and `field`.

**Into a lambda.** A handler whose `method` names the target's synthetic `lambda$...` method (More Culling's `@ModifyArg` into a lambda) is an injection into that method like any other; with `@Local`s, by name.

**A mixin's inner class reaching the mixin's members.** Mixin copies a mixin's anonymous or synthetic inner class per target (`InnerClassGenerator`), the mixin read as the target. OPWGB, for a mixin with one target, rewrites the inner class's calls of the mixin's instance methods and its reads and writes of the mixin's fields to calls of the graft: a `@Shadow` field through its limb (a write only when the mixin writes it too), a field of the mixin's own through its accessors, a `@Shadow` method through its limb, the mixin's own methods by their names in the graft (More Culling's anonymous quad emitter calling the mixin's `submit` and `bufferQuad`). Anything else it reaches is still not yet.

**What config plugins read.** `MixinService.getService().getBytecodeProvider().getClassNode(name)` gives the class file of the mod's mixin as Mixin's ASM `ClassNode`, read from the mod's class loader (it gave an empty node). `org.spongepowered.asm.util.Annotations` is OPWGB's, with Mixin's methods for reading annotations off nodes (`getVisible`, `getInvisible`, `getValue` with defaults, enums and lists). Fabric Loader's `VersionPredicate` (`parse`, `test`, `getTerms`, `getInterval`), `VersionInterval` and `VersionComparisonOperator` are OPWGB's, read as Fabric's `VersionPredicateParser`: `*` is any version; a wildcard (`2.0.x`) takes no operator but `=` and is `~2.0-` (two numbers: `^1-`; more: `>=` the lowest and `<` the next of the last number); a bound that isn't a semantic version is equality. conditional-mixin's `@Restriction`s (nested in More Culling) work through these.

**Indigo's insides.** Fabric API's Indigo renderer (`net.fabricmc.fabric.impl.client.indigo.`) isn't Embroidery's: Embroidery's Applique is the renderer, and `fabric-renderer-indigo` isn't a mod that's loaded. A mod whose class files name `fabric-renderer-indigo` (it asks whether it's there, More Culling through conditional-mixin) reaching Indigo's classes translates with a caveat (`ok*`): the classes are reached only where the mod is told Indigo is there, as on Fabric without Indigo. A mod that reaches them without asking is not yet.

**An `@Invoker` named as the class's own public method.** Mixin merges it over that method too (`MixinApplicatorStandard.mergeMethod`), as over a private one (8.38): the invoker calls itself, and so does the class's every call of it, a `StackOverflowError` on Fabric. RGCT does the same with the same warning; before 1.46 the class's public method answered it. A field's accessor named as the class's own public method still finds the class's method answering it (`getXSize`).

**A local set some instructions off a call or a field.** `@ModifyVariable` with `shift = BY` at `INVOKE` or `FIELD` sets the local at the point RGCT names there, as `@Inject` does (8.38): Architectury's `Gui.setScreen` sets its argument one instruction before the field's store, so the value stored is the one set.

### 8.47 The launchers' mirror, and reading cards (since 1.47.0)

**Why.** Launchers don't read `miracle.mod.toml`. Prism Launcher (and MultiMC, which it comes from) fills its instance's Mods page from what its `LocalModParseTask` finds in a jar, by exact path, the first of the jar's entries that is one of: `META-INF/mods.toml`, `META-INF/neoforge.mods.toml`, `mcmod.info`, `quilt.mod.json`, `fabric.mod.json`, `forgeversion.properties`. A jar with none shows as its file name, no version, no icon.

**`mcmod.info`.** So `bake` writes one at the jar's root from the card (3.2), in Forge's old plain array form: `modid` (the id), `name`, `description`, `version`, `mcversion` (the project's `minecraft`), `url` (`links.homepage`, else `links.source`; left out without either), `authorList`, `credits` (the contributors, `Name (role)` joined by `, `; left out without any) and `logoFile` (the icon; the largest of a table; left out without one). Prism reads `modid`, `name`, `version`, `description`, `authorList`, `url` and `logoFile` (from the jar), so its list shows the name, version and icon, and a selected mod's name (a link to `url`), authors and description; it marks the mod's loader `Forge`, which only shows in the Loaders column and as the icon of a mod without one. Nothing loads a jar by `mcmod.info` any more: Forge since 1.13 and NeoForge read `mods.toml`, Fabric and Quilt their own files, so the mirror is only read, never followed.

- A mod that brings its own `mcmod.info` in `resources/` keeps it; `bake` warns when it doesn't name the card's id and version (launchers show what it says).
- `launcher_mirror = false` (or `reflection = false`) in `miracle.project.toml` (3.3): no mirror.
- A card that is refused (3.2) is a heresy at `bake`, before anything is packed.
- The build of this repository writes the same file into its own mod jars (the library, Event Horizon, Embroidery, OPWGB, Apocrypha, the examples), with the same code (`io.github.hronosin.miracle.ModCard`, the loader's, which the toolchain and the build share). `miracle-loader.jar` and `miracle.jar` are not mods and carry none.

Checked on Prism Launcher 12.0.0 (an instance with MiracleLoader as its component lists its Mods page, and shows each mirrored mod's name, version, icon, authors and description), and in `test.sh` against a port of Prism's `ReadMCModInfo` and `loadIconFile` (`test-fixtures/PrismModInfo.java`).

#### `litany [folder | game folder | instance]` (alias `mods`)

```
miracle litany [<mods folder> | <game folder> | <Prism instance>] [--prism <folder>]
```

Lists the jars in a mods folder, a game folder's `mods/` (`.minecraft/` and `minecraft/` too), or a Prism instance's (by folder or shown name, as `consecrate` finds it); with nothing, `./mods`, else the project's most recently used `run/<side>-<version>/mods`. One row per jar, sorted by file name: name, version, id, loader, authors; under it, the description's first line (cut to the terminal's width, `COLUMNS`), or what is wrong with the jar. Each jar is read from the first of these it has: `miracle.mod.toml` (MiracleLoader), `fabric.mod.json` (Fabric), `quilt.mod.json` (Quilt; its contributors with a role naming owner or author are the authors), `META-INF/neoforge.mods.toml` (NeoForge), `META-INF/mods.toml` (Forge: its first `[[mods]]`, `${file.jarVersion}` from the manifest's `Implementation-Version`), and `mcmod.info` only when it has none of the others (`Forge (old)`, either form, the first entry, a leading `mod_` dropped). A jar with none of them is listed by its file name with `?`.

#### `hagiography <id | jar>` (alias `mod`)

```
miracle hagiography <id | jar> [--in <folder | instance>] [--prism <folder>]
```

One mod's whole card: name and version; id, loader, the file it was read from and the jar; the description, wrapped; then `Authors`, `Contributors` (with roles), `License`, `Links` (one per line), `Icon` and `Banner` (path and the PNG's size, or that it's missing), `Colour`, and for a MiracleLoader mod what launchers see (its `mcmod.info`, or only the file name). An id is looked up where `--in` says, else where `litany` looks. A jar whose card has problems prints them and exits 1; an id that isn't there is a heresy.

Both print colour (bold names, dim descriptions, the loader in cyan, problems in red) only when standard output is a terminal and `NO_COLOR` is unset or empty.

### 8.48 What a mod shows of itself, both ways (since 1.47.0)

**Fabric's metadata, carried over.** The translation's `miracle.mod.toml` (8.19, "The translation.") takes, besides id, name, version and authors, under the keys' plain names: `description` (a string, not blank); `contributors` (the names of `fabric.mod.json`'s, strings or `{name, contact}` objects, a nameless one left out; a contact isn't kept); `license` (a string as it is, an array joined by `", "`, of an object its `id` or else its `name`); `links` from `contact`: `homepage`, `sources` as `source`, `issues`, then the other keys in their order whose value is an http(s) URL (`discord`, `wiki`, anything else; an email or IRC address isn't a link), an inline table; `icon`: a string as before, a map of sizes as an inline table (`icon = { 16 = "a.png", 128 = "b.png" }`, only numeric keys). Strings are TOML basic strings: `\\`, `\"`, `\n` and `\t` escaped, CRLF and a lone CR as `\n`, other control characters dropped (the loader's TOML reads only those four escapes), the rest (unicode) as it is; a table's key bare when it's `[A-Za-z0-9_-]+`, else quoted. A translation is made again when OPWGB's jar changes (its cache key holds OPWGB's SHA-256), so translations made before 1.47 get the new keys.

**A MiracleLoader mod, as Fabric mods see it.** `FabricLoader.getModContainer`/`getAllMods` have every loaded mod; one without `fabric.mod.json` (not a translation) now answers from its own `miracle.mod.toml`, read by OPWGB's own small reader (`run.ModToml`: strings, arrays, inline tables, comments; what it can't read is skipped, the loader having said what's wrong):

- `getType()`: `miracle` (Fabric's are `fabric` and `builtin`; Mod Menu treats any other as a mod like any).
- `getName()`, `getVersion()` (Fabric's `Version.parse` of ours, as before), `getAuthors()`: the loader's.
- `getDescription()`: `description`, or `gospel`; else `""`.
- `getContributors()`: `contributors`, or `apostles`; `"Name: role"` (split at the first `": "`) becomes the person `"Name (role)"`, as Fabric has no roles and Mod Menu lists Fabric's contributors under "Contributors".
- `getLicense()`: `license`, one (or each of an array).
- `getContact()`: `links`, or `relics`, http(s) values only; `source` as Fabric's `sources`, the rest by their names.
- `getIconPath(size)`: `icon`, one for every size, or of a table of sizes Fabric's choice: the smallest at least `size`, else the biggest; a leading `/` dropped; without one in the file, the loader's.
- `getEnvironment()`: `*`. `getRootPaths()`: the mod's jar as a file system (a folder as it is), so `findPath(icon)` finds the icon.
- `getCustomValues()`: a `modmenu` object for Mod Menu: `badges = ["library"]` for `library = true`, and `links` with the links past homepage, source and issues (`discord` and `wiki` under Mod Menu's own keys `modmenu.discord`, `modmenu.wiki`, so its words name them; the others by their names, the first letter capital). None when there's nothing to say.

Translated mods answer from their `fabric.mod.json` as before, and Fabric Loader's own three (8.37) are as they were: the same lines on Fabric and here (the seven-mod bench, Jade's "Minecraft").

**A jar let out of another.** `ModContainer.getContainingMod()` gives the mod that carried a jar inside, as Fabric's does: `Nested.unpack` writes `parents.txt` beside the jars it lets out (a line each, the jar's name without `.jar` and the carrying mod's id, a top-level jar's own id since 1.47 rather than its file name), and a container finds its jar's line there (a translation's name starts with the name of the jar it was made of). Mod Menu lists such a library under its mod (Fabric Language Kotlin's 13), as on Fabric.

**Checked** by `test.sh` (`tests/fabric-portrait`, a Fabric mod with quotes, a CRLF, a tab, a backslash, unicode and a bell in its description, contributors as objects (one nameless), a license array, a contact with an email, an IRC address and a key with a space, an icon map: its translation's `miracle.mod.toml` compared whole, and what it prints of `tests/saint-mod` (every key, a table of three icons, a library), `tests/relic-mod` (the fun names), itself and the builtins; made again under a changed OPWGB jar; `[portrait] carried:` in the nested runs), and on a real 26.4.1 client with Mod Menu 22.0.0-rc.3, Sodium, Zoomify, YACL and Fabric Language Kotlin, against the same on Fabric Loader 0.20.1 with Fabric API 0.170.0 (a bench mod opening Mod Menu's screen, selecting mods and writing each of Mod Menu's entries out): Mod Menu, Sodium, Zoomify, YACL, Fabric Language Kotlin and its libraries, Fabric Loader, Java and Minecraft the same in name, version, authors, credits, description, website, issues, source, license, links, badges and parent; the details pane the same on screen; `saint-mod` shown with its description, its contributors' roles, its links (Source, Discord, Blog), its license, its icon.

Not done: Fabric Loader's own icon isn't in OPWGB's jar, so Mod Menu shows its "unknown" icon for it (on Fabric, the loader's scroll); `banner` and `color` have no counterpart in Fabric's metadata; a nested jar's `ModOrigin` is still `PATH` (Fabric's is `NESTED`).

### 8.49 Operations as calls; OPWGB's expressions by MixinExtras' grammar, a mixin of a mixin, patterns (since 1.48.0)

**Operations.** `Rgct.operation(String operator, String descriptor)` (`Rgct.OPERATION` = `"<operation>"`) names an operation on two numbers in the patched method's code, as a static call `(TT)T` on `java.lang.Object`: `+ - * / %` in `I`, `J`, `F`, `D`, and `<< >> >>> & | ^` in `I` and `J` (a shift is by an int: `(JI)J`). `Rgct.negation(String descriptor)` names `-x`, `(T)T`. Another operator, type, or a bit operation on `F` or `D`: `IllegalArgumentException`. `modifyResult`, `modifyArg`, `wrap` (`original` does the operation), `redirect` and the hooks at a call take them; `encore` counts them in the code's order. Bytes, shorts, chars and booleans are ints there. Not operations: what javac folds, `iinc` (`i++` of an int local), joined strings. Labeled `operation - of ints`, `negation - of ints`.

**OPWGB 1.15** (needs MiracleLoader 1.48), each as Mixin 0.8.7 and MixinExtras 0.5.5 have it in their sources:

- *Expressions* (8.23) are parsed by MixinExtras' grammar and precedence: also casts (`(Type) x`, a node of its own; boxing and unboxing are seen through), `x instanceof Type`, `?` for a name (`?(?).build()`), `new ?`, `::name`, `Type::new`, `Type.class`, `return`, `throw`, a store to an array's element. Choices (`a ? b : c`) are read where the code's branches meet: an expression matches either side. A definition given twice matches either. An operation, a negation, an `instanceof` and a load of a local are points too, under `@ModifyExpressionValue` and (but the load) `@WrapOperation`.
- *A mixin that extends another of the mod's mixins* (whose target is a superclass of its own): the other's members are found through it, its overrides stay overrides, `super.method()` reaches the method the other mixin put there.
- *Selectors by pattern* (`/^render/`, `name=/.../`, `desc=/.../`, `owner=/.../`): every method matching; given several, the last of owner, name, desc decides, as in Mixin's `MemberMatcher`.
- *`@At("FIELD")` without an opcode* counts the field's reads and writes together for `ordinal`.
- *Jars inside*: those `fabric.mod.json`'s `jars` lists, wherever in the jar they are; one it doesn't list stays inside, as under Fabric.
- *Mixin asked by mods*: `IMixinService.getClassProvider()` (`findClass`, `findAgentClass`), `getName()` says `Knot/Fabric`, `MixinEnvironment.getCurrentEnvironment()`, `getDefaultEnvironment()`, `audit()` (nothing to do: what's translated is checked already).

**Miracle Embroidery 0.21.** Fabric API's login networking, both sides (`ServerLoginNetworking`, `ServerLoginConnectionEvents`, `LoginPacketSender`, `ClientLoginNetworking`, `ClientLoginConnectionEvents`), over the game's `custom_query` packets: a question no receiver takes is answered as not understood; the login waits for every answer and for the futures given to `waitFor`. `FriendlyByteBufs` and `ClientTags` whole. `FabricCreativeModeInventoryScreen` with one page: mods' own creative tabs aren't here yet.

**Checked** by `test.sh` (`tests/scale-mod`, `tests/fabric-sums`, a jar inside `META-INF/embeddedJars`), the self-test (`login:` lines), and on real 26.4.1 clients: a probe mod's three login questions (answered by a global receiver, by one of the connection's own, and by none) in a world of one's own and on a dedicated server, the player joining after; Controlify 4.1.0 and Dynamic Crosshair starting, a world made, their screens opened. Not checked: Controlify with a controller; these against the real Fabric, line by line.

Not done: a mixin's constructor setting a field of the target's own (Debugify, one of its fixes); mods' creative tabs; `fabric:remove` in the server's own tags.

### 8.50 Resource conditions, keys' contexts, packs' overlays (since 1.49.0; Miracle Embroidery 0.22, OPWGB 1.15.1)

**Fabric's resource conditions** (`fabric-resource-conditions-api-v1`, all 38 members). A JSON file's `"fabric:load_conditions"` (one condition, or a list that must all hold) decides whether it's loaded; left out, it's as if it weren't there, and isn't parsed. Data asks for them, not code, so they're stitched whenever there is a Fabric mod: every pack's files, a world's too.

- The conditions: `true`, `false`, `not`, `and`, `or`, `all_mods_loaded`, `any_mods_loaded` (by OPWGB's `FabricLoader`: MiracleLoader's own mods count), `tags_populated`, `features_enabled`, `registry_contains`; mods register their own.
- Where: `SimpleJsonResourceReloadListener.prepare`, and each file of a data-driven registry (`RegistryLoadTask.PendingRegistration.loadFromResource`): recipes, advancements, loot tables, damage types, biomes and the rest. For a registry still loading, `registry_contains` looks for the entry's file.
- As under Fabric: conditions that can't be read are said in the log and the file is loaded; `features_enabled` fails for the registries read before the server's features are known.
- `"fabric:overlays"` in a `pack.mcmeta`: overlays laid when their condition holds, over the game's own.
- Not here: the order of keys in generated data (Fabric's data generator).

**Overlays of mods' own packs.** MiracleToolChain's `Scripture` reads a `pack.mcmeta` in a mod's jar: the folders its `"overlays"` name for this version of the game (and, with Embroidery, Fabric's) are laid over the mod's `data/` and `assets/`, as in any pack. Before, they were ignored.

**Keys' contexts** (`KeyMappingContext`, with it all 13 members of `fabric-key-mapping-api-v1`): `IN_GAME`, `IN_SCREEN`, `ALL`, `forScreen(...)`, or a mod's own. A key registered with one is down, and counts clicks, only while it's on; screens' presses come to it before mods' screen listeners; keys conflict in Controls only where their contexts do. Keys without one are as the game has them. Categories mods register are sorted after the game's, by id. The hooks are there only when a mod names `KeyMappingContext`.

**The API in the running version's shape.** Where Fabric API's shape differs between versions of the game (`ResourceCondition.test`), OPWGB checks a mod against the variant for the game it runs on, `miracle exhume --minecraft` against that version's, and `miracle lacuna` against all of them. Before, a mod for 26.4 was refused for calling what is only in 26.4's. fabric.mod.json's `provides` is kept (3.2).

**Checked** by `test.sh`, the self-test, and on real games: a mod with 24 files of conditions in each of recipes, advancements, loot tables and damage types, with both kinds of overlays, on dedicated servers 26.3 and 26.4.1, started and reloaded; seven keys pressed in the game, in chat and in options, and LambDynamicLights and Ok Zoomer, on 26.4.1 clients. Not compared with the real Fabric line by line.

## 9. The library

### 9.1 What it is

`miracle-toolchain.jar` is a mod (id `miracle-toolchain`, `depends = ["miracle>=1.0.0"]`) with an entrypoint. Its package is `io.github.hronosin.miracle.toolchain`. It has no privileges a mod couldn't have: everything below is built on RGCT and the API in section 8.

| part | alias | covers |
|---|---|---|
| `Omens` | `Events` | things that happen (9.4) |
| `Blessings`, `Blessing` | `Tweaks` | well-known game values with merge rules (9.5) |
| `Sermons` | `ChatCommands` | commands (9.6) |
| `Commandments` | `Config` | settings files (9.7) |
| `Scripture` | `Resources` | the mod jar's `data/` and `assets/` (9.8) |
| `Proclamations` | `Notices` | telling players things (9.9) |
| `Creation`, `Relic`, `Being` | `Content` | new items, blocks and entities (9.11) |
| `Shrine`, `Sanctuary`, `Vigil`, `Hallowed`, `Reliquary`, `Altarpiece`, `Vision` | | block entities, their blocks, ticking, inventories, their renderers, menus and screens (9.11) |
| `Telepathy`, `Scroll` | `Networking` | messages between client and server (9.12) |
| `Gestures` | `Keybinds` | keys (9.13) |
| `Communion` | `Handshake` | comparing mods when a player joins (9.14) |
| `Sacristy`, `Page` | `ModData` | a mod's own data in files, per world and per game (8.42) |
| `Phylactery` | `Attachments` | data worn by entities, block entities, chunks and levels (8.42) |

An alias is a subclass that adds nothing; `Events.playerJoined(...)` *is* `Omens.playerJoined(...)`.

### 9.2 When to call it

Handlers and changes MUST be added in `onLaunch()` or later, never in `transform()`.

The reason is class loading. A handler whose parameter is, say, a `ServerPlayer` loads `ServerPlayer` (and `Player`, `LivingEntity`, `Entity`) the moment the handler is created. During `transform()` that would put those classes beyond anyone's reach to patch (8.4). So the library does its patching up front (9.3), and mods only hand over their handlers later, when using game classes is safe.

Subscribing before launch (any `Omens` method, a change on a `Blessing` (`multiply`, `add`, `clamp`, `set`), `Sermons.preach`, `Scripture.reveal`, `Creation.item`/`block`/`entity`/`shrine`/`reliquary`/`vision`, a channel's `onServer`/`onClient`, `Gestures.key`) MUST fail with an error that says to use `onLaunch()`. Merely building a `Blessing` (`Blessings.jumpPower()`, `forPlayers()`, `when(...)`) doesn't. `Commandments`, `Proclamations`, `Telepathy.channel(...)`, `Communion.bothSides()`/`eitherSide()` and `Scroll`s involve no hooks and MAY be used any time (`Proclamations` and sending need a live game, of course).

A handler's *parameters* MUST NOT be client-only classes (`Minecraft`, `LocalPlayer`...): `onLaunch()` also runs on dedicated servers, where creating such a handler fails because the class doesn't exist. That's why `clientTick` takes a `Runnable`; reach for `Minecraft.getInstance()` inside.

### 9.3 The Prophecy

In its `transform()`, the library reads the classes of every mod whose `depends` includes `miracle-toolchain`, **without loading them**, and works out what each will use. Then it registers exactly those hooks, through `onBehalfOf` (8.6), in that mod's name.

What it reads: every `.class` entry of the mod jar outside `META-INF/`. What counts:

| call in the mod's bytecode (owner in the library package) | prepares |
|---|---|
| `Omens.<omen>` or `Events.<omen>` | the omen's hook (9.4) |
| `Blessings.<value>()` or `Tweaks.<value>()`, then within the same method a change on the returned `Blessing` (`multiply`, `add`, `clamp`, `set`) | one hook for that value and that kind of change |
| `Blessing.priority(n)` between the two, with `n` an integer constant | for `set`: the hook at priority `n` |
| a change whose value can't be traced within its method (the `Blessing` came from a field or a parameter) | that change for every value the mod names anywhere |
| `Sermons.preach` or `ChatCommands.preach` | the command-tree hook |
| `Scripture.reveal` or `Resources.reveal` | the pack hook |
| `Creation.item`/`block`/`entity`/`shrine`/`reliquary`/`vision`/`fluid` (or `Content.`) | the registry and creative-tab hooks (library's name), and the pack hook, already revealed (the mod's things need their assets); with `entity`, also the attribute, data-fixer and (clients) renderer hooks; with `vision`, also (clients) the screen and caption hooks; with `fluid` (since 1.27.0), also (clients) the fluid model hook |
| `Joshua.rate`/`standStill` (or `TickRate.`) | (since 1.27.0) the tick rate hooks (library's name, 9.16) |
| `Sacraments.fuel`/`compost`/`flammable`, or `strip`/`till`/`flatten`/`wax` (or `Uses.`) | (since 1.30.0) the hooks of that sacrament: fuel, compost, fire, or tools (library's name, 9.17) |
| `Shrine.enshrines`/`renderedBy` | (clients) the block entity renderer hook |
| `Being.spawns` | the natural spawning hooks |
| any call on `Telepathy`, `Networking` or a `Telepathy.Channel` | the wire hooks (library's name) |
| `Gestures.key` or `Keybinds.key` | the key hooks (library's name, clients only) |

It logs one line per mod: `MiracleToolChain foresees for <id>: <what>`, and a warning for every `priority(...)` whose argument isn't a constant. A mod foreseen to create things or use Telepathy is *bound* to both sides (9.14).

A call written in the mod counts whether or not it ever runs; that costs a hook that never fires, nothing more. A call the Prophecy can't see (made by reflection, from generated classes, or from another jar that doesn't itself depend on the library) finds no hook prepared, and MUST fail with an error saying so. Parts no mod uses MUST NOT patch anything. (The one exception is the library's own `/smite`, 9.10, which has its own switch.)

Creation, Telepathy, Gestures and Communion are shared machinery: one registry step, one wire, one keyboard, one handshake, installed once in the library's own name when any dependent uses them (Communion: always, unless switched off). What each mod adds is still checked against what the Prophecy foresaw for that mod.

At runtime, each hook loops over the handlers its mod added, in the order they were added. The mod calling is found from the call stack (the first class outside the library package) through `Mods.owner`.

### 9.4 Omens

| omen | handler | fires | game method (hook) |
|---|---|---|---|
| `serverStarted` | `Consumer<MinecraftServer>` | the world is loaded, before the first tick | `MinecraftServer#loadLevel()V` (return) |
| `serverStopping` | `Consumer<MinecraftServer>` | shutdown begins; the world is still there | `MinecraftServer#stopServer()V` (head) |
| `serverTick` | `Consumer<MinecraftServer>` | after every server tick | `MinecraftServer#tickServer(BooleanSupplier)V` (return) |
| `playerJoined` | `Consumer<ServerPlayer>` | a player is placed in the world | `PlayerList#placeNewPlayer(Connection, ServerPlayer, CommonListenerCookie)V` (return) |
| `playerLeft` | `Consumer<ServerPlayer>` | a player is about to be removed | `PlayerList#remove(ServerPlayer)V` (head) |
| `playerJumped` | `Consumer<ServerPlayer>` | a player jumps (server side) | `ServerPlayer#jumpFromGround()V` (head) |
| `chat` | `ChatJudge (player, message) → Verdict` | a chat message is about to be broadcast; `message` is its signed text | `ServerGamePacketListenerImpl#broadcastChatMessage(PlayerChatMessage)V` (head) |
| `blockBroken` | `BlockJudge (player, pos) → Verdict` | a player is about to break a block | `ServerPlayerGameMode#destroyBlock(BlockPos)Z` (head) |
| `entityHurt` | `HurtJudge (victim, source, amount) → Verdict` | a living entity is about to take damage; `amount` is before armor and before any mod's changes | `LivingEntity#hurtServer(ServerLevel, DamageSource, F)Z` (head) |
| `entityDied` | `BiConsumer<LivingEntity, DamageSource>` | a living entity dies, players included | `LivingEntity#die(DamageSource)V` and `ServerPlayer#die(DamageSource)V` (head) |
| `clientTick` | `Runnable` | after every client tick; never on a dedicated server (no hook is installed there) | `Minecraft#tick()V` (return) |
| `dawn`, `noon`, `dusk`, `midnight` (since 1.27.0) | `Consumer<ServerLevel>` (the overworld) | the overworld's day time passes 0, 6000, 12000 or 18000 (mod 24000): once, on the first server tick at or past it, whether time got there by ticking or `/time add`; going back (`/time set` to an earlier time) fires nothing, a jump of more than a day fires once; the first tick after the server starts only sets the reference | `MinecraftServer#tickServer(BooleanSupplier)V` (return), the time read as `ServerLevel#getOverworldClockTime()` (26.x; `getDayTime()` on 1.21.11, through the library's fallback) |

**Verdicts.** `SPARE` (alias `ALLOW`) lets it happen; `SMITE` (alias `CANCEL`) stops it: the chat message isn't sent; the block stays (`destroyBlock` returns false and the game resends the block to the player); the hit doesn't land (`hurtServer` returns false: no damage, no knockback). Within one mod, the first `SMITE` ends that mod's judging for the event. Across mods, RGCT's rule applies: any cancel wins.

Commands (`/...`) are not chat. Server omens fire on the dedicated server and the integrated one alike, on the server thread.

### 9.5 Blessings

```java
Blessings.<value>()                 // Blessing<LivingEntity>
    [.forPlayers() | .forType(Class)]   // narrow to a subtype
    [.when(predicate)]...               // more conditions, all must hold
    [.priority(n)]                      // only for set
    .multiply(x) | .add(x) | .clamp(min, max) | .set(x)
```

For `multiply` and `add`, `x` is a number, or a `ToDoubleFunction` of the entity evaluated each time the value is computed; `set` and `clamp` take numbers. Narrowing returns a new `Blessing`; each change takes effect from the call on, and lasts.

| value | what | type | game method, slot |
|---|---|---|---|
| `jumpPower` | how hard a living entity pushes off the ground | float | `LivingEntity#getJumpPower()F`, return |
| `movementSpeed` | walking speed | float | `LivingEntity#getSpeed()F` and `Player#getSpeed()F` (players compute it separately), return |
| `fallDamage` | fall damage after vanilla's own math | int | `LivingEntity#calculateFallDamage(DF)I`, return |
| `damageTaken` | incoming damage, before armor | float | `LivingEntity#hurtServer(ServerLevel, DamageSource, F)Z`, argument 3 |

Jump power and speed of a player's own movement are computed on that player's client; a mod changing them for players belongs on the client too.

**Merging.** Every mod's changes to a value combine, in any load order:

```
value = clamp( (base + Σ adds) × Π factors )      base = vanilla's value, or the winning set
```

- `set`: the highest priority wins. Within one mod, the last applicable `set` at a priority wins. Two mods setting different values at the same priority are a tie, settled by 8.43's rules (since 1.45.0); the library's merge for each value is neutral: `hurt` for `fallDamage` and `damageTaken` (as the game takes two blows inside the invulnerability frames: the bigger one), `dice` for `jumpPower` and `movementSpeed`. Only a tie the merge can't settle (two `insist`s; a raw RGCT hook's plain set against a blessing's) is a conflict, reported with both mods' names.
- `suggest(x)` (since 1.45.0): a set taken only if no mod sets the value; `insist(x)`: a set that wins a tie at its priority over plain sets (8.43). Both take `priority(n)` like `set`.
- `clamp`: all ranges apply (their intersection); ranges that don't overlap are a conflict.
- Integer values are rounded to the nearest integer at the end; `set` on an integer value rounds its argument.
- `forType` with a class that can never be the value's owner, and `clamp` with `min > max`, MUST fail immediately.

### 9.6 Sermons

- `Sermons.preach(Consumer<CommandDispatcher<CommandSourceStack>>)` and `Sermons.preach(Pulpit (dispatcher, buildContext))` register code that adds commands. It runs for **every** command tree the game builds (at start, on `/reload`, per world in singleplayer), right after vanilla's own commands are in. Hook: `Commands#<init>(CommandSelection, CommandBuildContext)V` (return).
- `Sermons.reply(source, text)` sends a white reply to whoever ran the command (not broadcast to operators); `Sermons.rebuke(source, text)` a red one.
- Commands are plain Brigadier; permissions, arguments and suggestions work as in vanilla. Clients need nothing installed.

### 9.7 Commandments

`Commandments.mine()` (the calling mod's; any time), `Commandments.of(rgct)` (in `transform()`), `Commandments.of(name)`: the settings in `<configDir>/<name>.toml` (`configDir` from 4.2; `name` matching `[A-Za-z0-9_.-]+`).

| getter | returns |
|---|---|
| `number(key, default, comment)` | double; integers are accepted |
| `integer(key, default, comment)` | long; a decimal is rounded, with a warning |
| `flag(key, default, comment)` | boolean |
| `text(key, default, comment)` | string |
| `list(key, default, comment)` | list of strings |

Rules:

- The file is read once, when the object is made; `reload()` reads it again.
- A key missing from the file is **appended** with its comment (`# ...` lines) and its default; a new file starts with a two-line header. Nothing else in the file is ever rewritten: the player's values, comments and order stay.
- A value of the wrong type is reported (`Thou shalt not`) and the default is used for this run. The file isn't touched.
- A file that doesn't parse is reported (each time it is read); every setting uses its default, and the file MUST NOT be written to while it's broken.
- Keys match `[A-Za-z0-9_-]+`; anything else is a programming error and throws.

### 9.8 Scripture

`Scripture.reveal()` adds the mod jar's `data/` and `assets/` to the game's built-in data pack and resource pack.

- The jar's namespaces are the folder names under `data/` and `assets/`, found at startup. A jar with none gets a warning and nothing is added.
- Since 1.6.0, each revealing mod's jar is a pack of its own (`PathPackResources` over the jar, id `miracle/<mod id>`, built-in, no known-pack info), put right after the pack whose id is `vanilla` (or first, if there is none) in every resource manager the game makes, in mod order. Hook: one for all mods, in the library's name: `MultiPackResourceManager#<init>(PackType, List)` (`interceptHead`, which replaces the list), so client resources, server data, `/reload` and the client's known-pack manager all get it. The jar is opened as a zip file system the first time, and stays open.
- Since it's a pack, what the game merges across packs merges, with vanilla's and with other mods': tags (unless `"replace": true`), atlases, `sounds.json`, languages. Anything else replaces the file of a pack below (vanilla's), and is replaced by the packs above (the player's). Every namespace works this way, `minecraft` and other mods' (`c`) included.
- Files are always on; there's no pack to enable, and the pack isn't listed in the game's pack screens or `/datapack list`.
- Since 1.23.0, the library also reveals, in its own name, every mod whose jar has `META-INF/opwgb/plan.txt` (a Fabric mod translated by OPWGB): under Fabric every mod's files are a pack without asking.
- (Before 1.6.0 the jar was one more root of the built-in vanilla pack, hooked at `VanillaPackResourcesBuilder#build(PackLocationInfo)`: files in the `minecraft` namespace were ignored, and two mods' files at the same path didn't merge.)

### 9.9 Proclamations

No hooks; each call sends packets whose shape hasn't changed across the supported versions.

| call | sends |
|---|---|
| `overlay(player, text)` | a line above the hotbar (`ClientboundSetActionBarTextPacket`) |
| `title(player, title, subtitle[, fadeIn, stay, fadeOut])` | timing, the optional subtitle, then the title; default timing 10, 60, 20 ticks |
| `broadcast(server, text)` | a system chat line to every player |

`overlay` and `broadcast` accept a `String` or a `Component`; `title` takes `Component`s, and the subtitle MAY be null.

### 9.10 `/smite`

The library's own command, and its only useless feature:

- `/smite [reason]`, owner permission level (`Commands.LEVEL_OWNERS`) only;
- replies `So be it.`, then on the next server tick throws `Smitten by MiracleToolChain: <reason>` (default reason: "thou hast asked for it"). The game handles it like any crash: a crash report in `crash-reports/`, then its normal shutdown;
- controlled by `smite` (default `true`) in `config/miracle-toolchain.toml`, read at startup. When `false`, neither the command nor its tick hook exists.

### 9.11 Creation

```java
Relic<Item>  water = Creation.item("holy_water", p -> new Item(p.stacksTo(16))).inTab("food_and_drinks");
Relic<Block> altar = Creation.block("altar", p -> new Block(p.strength(2f))).inTab("functional_blocks");
```

- `item(name[, factory])` and `block(name[, factory])` MUST be called in `onLaunch()` (9.2). Names match `[a-z0-9_./-]+`; the id is `<namespace>:<name>`, the namespace being the mod id with `-` as `_`. The same id twice MUST fail. Called once the registries are built, they MUST fail too ("frozen").
- The factory receives properties that already carry the id (`Item.Properties.setId`, `BlockBehaviour.Properties.setId`). Defaults: `new Item(p)`; `new Block(p.strength(1f))`.
- `block(...)` also makes an item that places the block (`BlockItem`, same id, named from the block), reachable as `relic.item()`, and links it so `block.asItem()` finds it.
- `inTab(id)` puts the item (for a block, its item) in a creative tab: `building_blocks`, `colored_blocks`, `natural_blocks`, `functional_blocks`, `redstone_blocks`, `tools_and_utilities`, `combat`, `food_and_drinks`, `ingredients`, `spawn_eggs`, or any tab's full id. It shows there and in search.
- `Relic.get()` is the thing itself; before the registries are built it throws. `exists()`, `id()`.

Mechanics:

| step | hook |
|---|---|
| blocks, in call order, then items, registered after vanilla's and before the registries freeze; each new block state gets the next network id, in the same order on every side | `BuiltInRegistries#freeze()V` (head) |
| items added to their tabs whenever the game fills a tab | `CreativeModeTab#buildContents(ItemDisplayParameters)V` (return) |

**Entities.**

```java
Being<Heretic> heretic = Creation.entity("heretic",
        () -> EntityType.Builder.of(Heretic::new, MobCategory.MONSTER).sized(0.6f, 1.95f))
    .attributes(() -> Zombie.createAttributes())
    .looksLike("zombie")
    .spawnEgg();
Being<ThrownHolyWater> thrown = Creation.entity("thrown_holy_water",
        () -> EntityType.Builder.<ThrownHolyWater>of(ThrownHolyWater::new, MobCategory.MISC).sized(0.25f, 0.25f))
    .looksLikeItem();
```

- `entity(name, builder)` takes a *supplier* of the builder, called when the registries are built: the builder touches game classes that mustn't be touched in `onLaunch()`. Names and ids as for items; the same entity id twice MUST fail.
- `Being` is to entity types what `Relic` is to items: `get()` (the `EntityType`, throws before the registries are built), `exists()`, `id()`. Its setters MUST be called before the registries are built:
  - `attributes(supplier)`: the living entity's attributes, built the first time the game asks (attributes can't be read until the registries are frozen). A living entity without them can't be made; the game says so.
  - `spawnEgg()`: an item `<name>_spawn_egg` (a `SpawnEggItem` carrying the type), in `spawn_eggs`; `egg()` is its `Relic`.
  - Looks, by name so a dedicated server never loads a renderer: `looksLike("zombie")` borrows a vanilla entity's renderer (the entity SHOULD extend that entity's class, whose fields the renderer reads); `looksLikeItem()` draws the carried item (`ThrownItemRenderer`, for `ItemSupplier` entities such as `ThrowableItemProjectile`s); `renderedBy("com.example.MyRenderer")` makes the mod's own `EntityRenderer`, which needs a public constructor taking `EntityRendererProvider.Context`; `sculpted()` draws a model of the mod's own (below). With none, or a vanilla name the game can't draw, the entity is invisible and the log says so.
  - `spawns(weight, min, max, biomes...)`: natural spawning (below).

**Models.** `sculpted()` draws a mob from `assets/<ns>/geo/<name>.geo.json`, a geometry in Bedrock's format (what Blockbench saves for "Bedrock Entity" and "Generic Model" projects), painted with `assets/<ns>/textures/entity/<name>.png`; `sculpted(geometry, texture)` names other files (`"ns:name"` is `assets/ns/geo/name.geo.json`; the texture is a full id). The first geometry in the file is used:

- bones become model parts, under their `parent` (a missing parent is noted, and the bone hangs from the root); a bone's `pivot` and `rotation` become the part's pose;
- cubes become boxes: `origin`, `size`, box `uv`, `inflate`, `mirror` (a cube's own, or its bone's). Bedrock's origin is at the feet with Y up and every coordinate absolute; Java's is 24 pixels up with Y down, relative to the part's pivot. A part is at `(px, 24 − py, pz)`, or `(px − ppx, −(py − ppy), pz − ppz)` under a parent pivoted at `pp`; a box at `(ox − px, py − oy − h, oz − pz)`; rotations carry over as they are, in degrees (Blockbench exports them in Java's sense already);
- a cube with a `rotation` becomes a part of its own, `<bone>_r<n>`, turned about the cube's `pivot` (Java boxes can't rotate);
- per-face UV (which Java models can't do) is read as box UV from the north face, with a warning; `description.texture_width`/`height` size the texture (64 by default).

Parts move by name: the part named `head` (any case) follows the mob's gaze; parts with `leg` in their name swing as it walks (1.4 × the walk speed), parts with `arm` against them (1.0 ×); `right` in the name goes first, `left` half a step later, and unnamed pairs alternate. Everything else keeps the pose the file gives it. The model is read again on every resource reload (F3+T). A file that is missing or can't be read is logged with the reason, and the mob is drawn as a 16-pixel block. Sculpted beings MUST be `Mob`s; they are drawn by a `MobRenderer` with a shadow of half their width.

**Animations.** If `assets/<ns>/animations/<name>.animation.json` exists (the geometry's name; Bedrock's format, what Blockbench exports), its animations play by the last part of their names (`animation.heretic.walk` is `walk`), unless the being has animation controllers (below):

- `idle` loops while the mob stands; `walk`, `walking`, `move` or `run` loops at the mob's life time, weighted by how fast it walks (`min(1, 1.5 × speed)`), and idle fades out as it does; `attack` or `swing` plays through a melee swing (its progress × the animation's length); `death` or `die` plays while it dies (`deathTime / 20` seconds). Other names play only when code asks (`Rites`, below).
- Each frame starts from the file's pose. Without a walking animation, parts still move by name as above; with one, they don't. The `head` still looks where the mob looks, on top of any animation.
- Channels: `rotation` (degrees, added), `position` (pixels, added, Y up as in Bedrock), `scale` (multiplied). A channel is a constant or keyframes by time; a keyframe is a value or `{pre, post, lerp_mode}`, `linear` or `catmullrom`. `loop`: `true` wraps, `hold_on_last_frame` and `false` hold the end; `animation_length` defaults to the last keyframe.
- A value is a number or Molang: numbers, `true`, `false`, `+ − * /`, comparisons, `&&`, `||`, `!`, `?:`, parentheses; `math.` `sin`, `cos` (degrees), `abs`, `sqrt`, `exp`, `ln`, `floor`, `ceil`, `round`, `trunc`, `min`, `max`, `pow`, `mod`, `clamp`, `lerp`, `random`, `pi`, and since 1.8.4 `asin`, `acos`, `atan`, `atan2` (degrees), `random_integer` (both ends included), `die_roll`, `die_roll_integer`, `hermite_blend`, `lerprotate`, `min_angle` (to [-180, 180)); `query.`/`q.` `anim_time`, `life_time`, `ground_speed`, `modified_move_speed`, `modified_distance_moved`, `head_x_rotation`, `head_y_rotation`, and since 1.6.0 `is_on_ground`, `is_in_water`, `is_moving`, `is_baby`, `health`, `max_health`, `attack_time` (a melee swing's progress, 0 to 1), `is_alive` (0 while dying), `delta_time`, and the mod's own (`Being.query`, below). Since 1.6.0, variables (`variable.`/`v.`, `temp.`/`t.`) are kept per entity (on each client, from frame to frame), and a value may be statements: `;`-separated, assignments to variables (`v.x = v.x + 1`), `return`; such a value is worth what it returns, or its last statement. Unknown queries are logged and read as 0. Since 1.30 an expression nesting more than 256 deep, or with more than 4096 operands, is noted and read as 0, and JSON nesting more than 512 deep is an error: files can come from a server's pack.
- The file is read again on every resource reload; one that can't be read is logged, and the model moves by part names instead.

**Animation controllers** (since 1.6.0). If `assets/<ns>/animation_controllers/<name>.animation_controllers.json` (or `.animation_controller.json`) exists, Bedrock's controllers decide what plays, instead of the names above:

- Every controller in the file runs at once, each in one state at a time, starting in `initial_state` (or `default`, or its first). A state plays its `animations`, each a name (full, or its last part: `walk`) or `{name: weight}`, the weight a number or Molang. Its `transitions`, `[{state: condition}, ...]`, are tried in order every frame, and the first condition that holds moves the controller there (one move per frame). `on_entry` and `on_exit` are Molang statements (a string or a list), run as the state is entered and left: that's how variables are set. `blend_transition` (seconds) crossfades from the old state's animations to the new one's; a curve (`{"0.0": …, "0.5": …}`) blends over its last time. `query.anim_time` is the time since the state was entered.
- `particle_effects` and `sound_effects` aren't played (logged once). A transition to a state that doesn't exist, or an animation the animation file lacks, is logged once and skipped.
- The `head` still looks where the mob looks, and what code plays (`Rites`) plays on top.
- `Being.query(name, value)` adds `query.<name>` (and `q.<name>`): `value` of the entity, worked out on the client every frame, a number. It sees what the client knows of the entity, so a state that lasts (angry, charging) reaches every client, late ones included, through the entity's own synced data. Names are `[a-z_][a-z0-9_]*`; a `query.` prefix is dropped; a name twice MUST fail; one that throws reads as 0 and is logged once.
- `-Dmiracle.animations=trace` (client) logs every state move and every rite, per entity.

**Rites** (`Animations`, since 1.6.0). `Rites.play(entity, name)` plays a sculpted being's animation (full name, or its last part) on top of whatever it's doing; `Rites.stop(entity, name)` stops it. From the server it is sent (a library Telepathy channel) to every player within the entity type's client tracking range; from a client it plays on that client only. Those who come into range later don't see it. `loop: true` plays until stopped, `hold_on_last_frame` holds its end until stopped, the rest play once and end by themselves; playing one that's playing starts it again. A name the model lacks, or an entity that isn't sculpted, is logged once on the client. A mod calling `Rites` gets Telepathy prepared (9.3) and is bound (9.14).

**Natural spawning.** `spawns(weight, min, max, biomes...)` lets a being turn up by itself in groups of `min` to `max`, in the given biomes (ids, or `#tags`), with `weight` against the other mobs of its category there. It MAY be called more than once. Everything else follows the entity type's `MobCategory`: which cap it counts against; where it spawns (water categories in water, the rest on the ground, by the `MOTION_BLOCKING_NO_LEAVES` heightmap); and its rules (`MONSTER`: `Monster.checkMonsterSpawnRules`, in the dark and not in peaceful; `CREATURE`: `Animal.checkAnimalSpawnRules`, on grass in the light; others: `Mob.checkMobSpawnRules`). A `MISC` being never spawns naturally, and the log says so. It spawns during play, not when chunks are generated.
- Names: `entity.<ns>.<name>` in the lang file. Drops: `data/<ns>/loot_table/entities/<name>.json`, none without one.

Mechanics:

| step | hook |
|---|---|
| blocks, in call order, then entity types, then items (spawn eggs need their type), registered after vanilla's and before the registries freeze; each new block state gets the next network id, in the same order on every side | `BuiltInRegistries#freeze()V` (head) |
| items added to their tabs whenever the game fills a tab | `CreativeModeTab#buildContents(ItemDisplayParameters)V` (return) |
| our types' attributes answer before vanilla's map | `DefaultAttributes#getSupplier(EntityType)` and `#hasSupplier(EntityType)` (head) |
| our types need no save-data fixer, and the builder doesn't log an error about it | `Util#fetchChoiceType(TypeReference, String)` (head, for our ids) |
| renderers join the game's providers before anyone reads them (clients) | `EntityRenderers#createEntityRenderers(Context)` and `#validateRegistrations()` (head) |
| our beings join the mobs that may spawn at a spot, where their biomes match (the method's parameters changed in 26.3, so it is hooked by name and copes with both) | `NaturalSpawner#mobsAt` (return) |
| where and how they spawn | `SpawnPlacements#getPlacementType(EntityType)`, `#getHeightmapType(EntityType)` and `#checkSpawnRules(EntityType, ServerLevelAccessor, EntitySpawnReason, BlockPos, RandomSource)` (head, for our types) |


**Block entities.**

```java
Relic<Block> altar = Creation.block("altar", p -> new Sanctuary(p.strength(2f)));
Shrine<AltarEntity> altarEntity = Creation.shrine("altar", AltarEntity::new, altar);
Shrine<Reliquary> stash = Creation.reliquary("stash", 3, Creation.block("stash", p -> new Sanctuary(p)));
```

- `shrine(name, factory, blocks...)` makes a block entity type held by `blocks` (at least one; each MUST be a `Relic` from `Creation.block`, and holds one shrine at most). `factory` makes a block entity for a position and state, usually a constructor. Names and ids as for items; the same shrine id twice MUST fail. `Shrine` is to block entity types what `Relic` is to items: `get()`, `exists()`, `id()`, and `create(pos, state)`.
- Holding blocks MUST be `EntityBlock`s; one that isn't is logged. `Sanctuary` is a `Block` and `EntityBlock` that finds its shrine by itself (the one naming it) and:
  - makes the block entity through the shrine;
  - ticks it if it implements `Vigil` (`serverTick()` on the server, `clientTick()` on clients, both empty by default): the first block entity made tells, and a shrine whose entities don't keep vigil gets no ticker at all;
  - opens its menu on a right click with nothing to use (`useWithoutItem`) when the block entity is a `MenuProvider`, and reports it as the block's menu provider.
  It MAY be extended for shapes, facing and the rest.
- `Hallowed` is a `BlockEntity` whose saved data (`saveAdditional`) is sent to nearby clients when their chunk loads and whenever `sync()` is called (which also marks it to be saved).
- `enshrines(slot)` shows the item in the block entity's container slot `slot` above the block, turning slowly and bobbing: the same on every version. A `Reliquary` whose shrine enshrines a slot sends every change of its items to nearby clients by itself; other block entities MUST sync their items.
- `renderedBy("com.example.AltarRenderer")` draws it with a renderer of the mod's own: a class with a public constructor taking `BlockEntityRendererProvider.Context` that either extends `Altarpiece<T>`, whose `render(blockEntity, pose, collector, light, partialTick)` is called every frame on every supported version (the library implements the game's interface around it; `viewDistance()` defaults to 64), or implements the game's `BlockEntityRenderer` itself (full control; its `submit` takes a `CameraRenderState`, which moved between 1.21.11 and 26.1). A class that can't be made is logged, and the shrine falls back to enshrining slot 0.
- `Reliquary(type, pos, state, rows)` is a container block entity with `rows` × 9 slots (1 to 6; other counts MUST fail): saved with the world (`ContainerHelper`), dropped when the block goes, reachable by hoppers, named after its block (or an anvil's name), opened in vanilla's chest menu of that many rows. `createMenu(id, inventory)` MAY be overridden for a menu of one's own; `sync()` sends the items to nearby clients. `reliquary(name, rows, blocks...)` is `shrine` with a plain Reliquary.

**Menus.**

```java
Vision<AltarMenu> altarMenu = Creation.vision("altar", AltarMenu::new)
        .caption(menu -> Component.literal(menu.progress() + "%"));
```

- `vision(name, factory)` makes a menu type; `factory` makes the client's half from a container id and the player's inventory (the server fills it in as the screen opens). `Vision`: `get()` (the `MenuType`), `exists()`, `id()`. The server's half is made by whoever opens it: a `Reliquary`'s `createMenu`, or `open(player, title, factory)`, which opens it from the server (a no-op on clients).
- Screens, by name so a dedicated server never loads one: a menu extending `ChestMenu` gets vanilla's chest screen; otherwise `screen("com.example.AltarScreen")` names an `AbstractContainerScreen` with a public constructor taking (the menu or a supertype, `Inventory`, `Component`). With neither, or a class that can't be made, the screen doesn't open and the log says why.
- `caption(function)` is a line of text drawn at the right end of the screen's title row, asked for every frame from the client's menu; null or empty draws nothing. It works on any screen of the vision, and is the portable way to show a number: screen code itself differs between versions (26.x draws through `GuiGraphicsExtractor`, 1.21.11 through `GuiGraphics`), so a screen class of one's own may need a fallback per version (6.4).
- `screen` and the other setters MUST be called before the registries are built; `caption` MAY be changed any time.

Mechanics (in addition to the table above):

| step | hook |
|---|---|
| block entity types right after blocks, menu types after items, made through their private constructors (found by shape, not name) | `BuiltInRegistries#freeze()V` (head) |
| our menus' screens, made instead of vanilla's lookup (clients) | `MenuScreens#create(MenuType, Minecraft, int, Component)V` (head, for our types) |
| captions (clients) | `AbstractContainerScreen#extractLabels(GuiGraphicsExtractor, II)V` (return); on 1.21.11 `#renderLabels(GuiGraphics, II)V`, through the library's fallback |
| block entity renderers join the game's providers before anyone reads them (clients) | `BlockEntityRenderers#createEntityRenderers(Context)` (head) |

Blocks, items, entity types, block entity types, menu types and block states travel as numbers, so client and server MUST have the same mods creating the same things in the same order; Communion (9.14) checks it at the door.

Everything besides code (models, textures, names, loot tables) comes from the jar's `resources/`: a mod that creates things has them revealed automatically (9.3). `miracle scribe` writes a starting set (5.2).

**Fluids** (since 1.27.0). `Creation.fluid(name)` (or `fluid(name, maker)`) is a `Spring`: a source fluid `<ns>:<name>`, a flowing fluid `<ns>:flowing_<name>`, a liquid block `<ns>:<name>` (the game's `LiquidBlock`, with water's block properties under its own id, no item) and a bucket `<ns>:<name>_bucket` (the game's `BucketItem`, stacks to 1, an empty bucket as its remainder); names as for `relic` (an id taken by a block or an item is refused). Its setters MUST be called before the registries are built: `color(rgb)` (a constant tint; none by default), `textures(still, flow)` (block textures by id; by default the game's `water_still`, `water_flow` and, seen through glass, `water_overlay`, tinted like water where no color is given), `light(level)` (0 to 15, of the block), `tickDelay(ticks)` (5; at least 1), `dropOff(levels)` (1, from 1 to 7), `spreadDistance(blocks)` (4, from 0 to 8), `infinite(boolean)` (true: two sources make a third), `whenInside(Consumer<Entity>)` (server, each tick an entity is in it), `inTab(id)` (the bucket). `source()`, `flowing()` (throw before the registries are built), `block()`, `bucket()`, `exists()`, `id()`.
- Its halves are `Spring.Flow`s, the game's `FlowingFluid` with the spring's numbers: water's rules otherwise (what it washes away drops, it can be replaced from above by another fluid, explosion resistance 100, the bucket-filling sound). A mod's own `Flow` subclass, through `fluid(name, MyFlow::new)` (a `Flow.Maker`: `(spring, source) → Flow`, passing both to Flow's constructor, else `IllegalStateException`), may override anything the game lets a fluid override.
- Made at the same step as blocks, before them: both halves registered, their states added to `Fluid.FLUID_STATE_REGISTRY` after the game's, then the block (with the other blocks) and the bucket (with the items). Fluids join the inventory Communion compares (`fluid <ns>:<name>`).
- How things move in it is the game's fluid tags (data): in `minecraft:water` it's swum in, in `minecraft:lava` it burns.
- Looks (clients): each time resources load, the game's fluid models (`FluidStateModelSet#bake(MaterialBaker)Ljava/util/Map;`, return) get one more model per spring, for both halves; a model whose textures fail to bake is logged and left out. On 1.21.11 (since 1.27.1, through the library's fallback), with no fluid models: `LiquidBlockRenderer#tesselate`, head and return, notes on the drawing thread which spring is drawn; right after its call to `BiomeColors#getAverageWaterColor` the color it returns becomes the spring's (or white for a spring with its own textures and no color), and its own textures, from the blocks atlas of the renderer's `MaterialSet` (`LiquidBlockRenderer#<init>`, head), replace the two `TextureAtlasSprite` locals water's were picked into; water's overlay stays. A spring in the lava tag is drawn as lava.
- 26.4 (through the library's fallback): a fluid is one `Fluid` with a source property, so both halves are the same object, registered once as `<ns>:<name>`; its `Fluid.Properties` name the bucket.

### 9.12 Telepathy

```java
static final Telepathy.Channel PRAYER = Telepathy.channel("hallelujah:prayer");
PRAYER.onServer((player, scroll) -> ...);     // server thread
PRAYER.onClient(scroll -> ...);               // client thread
PRAYER.toServer(scroll);  PRAYER.toPlayer(player, scroll);  PRAYER.toEveryone(server, scroll);
```

**Channels.** A name `namespace:path` (lowercase). The same name is the same channel, on both sides; two names whose hashes collide MUST fail at `channel(...)`. `toServer` returns false where there's no server to send to (title screen, dedicated server).

**Scrolls.** A message is a `Scroll`: values written in order (`writeInt`, `writeLong`, `writeDouble`, `writeBoolean`, `writeString`, `writeBytes`), read back in the same order. Each value carries a type tag; reading the wrong type, past the end, or a length that lies MUST fail with a message naming what was found. `toString()` shows the contents (`[string "amen", int 3]`). A received scroll is read-only; a new one is write-only.

**Wire.** Everything travels in one custom payload, `miracle:telepathy`, whose body is a batch:

```
batch   = 'M' 'T' version:u8(1) seq:varint count:varint message*
message = channel:i32 (FNV-1a of the name) length:varint scroll
```

- Each side queues what it sends during a tick and flushes it once, at the end of its tick (server: `MinecraftServer#tickServer` return; client: `Minecraft#tick` return), as one batch, or as several if the tick's messages exceed the limit: 32,000 bytes client to server, 1,000,000 server to client (the game's own limits are 32 KiB and 1 MiB). A single scroll over the limit MUST fail at send time.
- `seq` counts batches per connection and direction, from 1. The client starts again at 1 on every new connection.
- Channel names never cross the wire. Nothing received is ever executed: a message only reaches a handler the receiving side registered for that channel. Messages for channels a client doesn't know are ignored (a mod it doesn't have).
- Hooks: `CustomPacketPayload$1#findCodec(Identifier)` (head: answers with our codec for our id, both directions; other ids go on to vanilla's), `ServerGamePacketListenerImpl#handleCustomPayload(ServerboundCustomPayloadPacket)` (head: hands the batch to the server thread), `ClientPacketListener#handleCustomPayload(CustomPacketPayload)` (head: handles ours and stops there).
- A handler that throws is logged with its channel; the connection and the other handlers carry on.

**The Inquisition.** On the server, per connection, each batch from a client is examined before any handler sees it:

| heresy | when |
|---|---|
| out of order | its `seq` isn't the last honest one plus 1 (replayed, reordered, skipped, forged). Only an honest batch moves the count, so a forged number can't make the real next one look late. |
| flood | more batches in one server tick than `inquisition_batches_per_tick` (default 4) |
| unknown channel | a message for a channel the server doesn't know |
| malformed | anything that doesn't parse as exactly one batch, or larger than the client's limit |

Each heresy is logged (`Inquisition: <player> <what>. Penance: <action>.`), then `inquisition` in `config/miracle-toolchain.toml` decides: `log` (carry on, where possible), `drop` (default: the batch is discarded), `kick` (discarded, and the player disconnected). This catches packets made by tools that don't speak the protocol; a client built on this very code sends honest-looking lies, so servers MUST still validate what handlers are told.

### 9.13 Gestures

```java
Gesture pray = Gestures.key("pray", "G", () -> PRAYER.toServer(new Scroll()));
```

- `key(name, defaultKey, action)` MUST be called in `onLaunch()`; after the game has read its key settings it MUST fail. Names match `[a-z0-9_.-]+`.
- Keys are named, not numbered (key numbers changed meaning when the game moved from GLFW to SDL in 26.x; the names in `options.txt` didn't): a letter or digit, `F1`–`F24`, `KP_0`–`KP_9`, `SPACE`, `ENTER`, `TAB`, `BACKSPACE`, `INSERT`, `DELETE`, `HOME`, `END`, `PAGE_UP`, `PAGE_DOWN`, `UP`, `DOWN`, `LEFT`, `RIGHT`, `CAPS_LOCK`, `LEFT_SHIFT`, `LEFT_CONTROL`, `LEFT_ALT`, `RIGHT_SHIFT`, `RIGHT_CONTROL`, `RIGHT_ALT`, punctuation (`MINUS`, `EQUAL`, `COMMA`, `PERIOD`, `SLASH`, `SEMICOLON`, `APOSTROPHE`, `LEFT_BRACKET`, `RIGHT_BRACKET`, `BACKSLASH`, `GRAVE`), `NONE` for unbound, or the game's own name (`key.keyboard.g`, `key.mouse.middle`). Case and `_`/space don't matter. An unknown name MUST fail.
- The key appears in Options → Controls, rebindable, as `key.<ns>.<name>` in a category `key.category.<ns>.keys`, and is saved in `options.txt` like vanilla's. Their display names come from the mod's `lang` files.
- The action runs on the client thread once per press, while no screen is open. `Gesture.isDown()` tells whether it's held. On a dedicated server everything here does nothing.
- Hooks (clients only): `Options#load()V` (head: adds the gestures to the options' full key list, the longest `KeyMapping[]` it has, before `options.txt` is read), `Minecraft#tick()V` (return: presses become actions).

### 9.14 Communion

When a player joins, before they are in the world, the server and the client compare their mods; a mismatch ends with a list of what's wrong on the player's disconnect screen, instead of a crash on the first unknown block.

**Bound mods.** A mod MUST be on both sides, in versions that *commune*, when it is *bound*:

- the Prophecy foresaw it creating things or using Telepathy (9.3); a mod that creates things stays bound whatever it says;
- it called `Communion.bothSides()` (a server mod whose client half matters);
- not if it called `Communion.eitherSide()` (Telepathy that copes with silence), unless it creates things;
- the library itself is bound whenever another mod is.

Everything else (omens, blessings, commands, keys) is one side's business.

**Versions that commune** (since 1.6.0): two versions of a mod commune when they are the same string, or when one of them declares `communes_since` (3.2) and the other is between that and itself, both included (versions compared as in 8.2). The newer side knows which older ones it still understands, so it decides; an older side's `communes_since` says nothing about newer versions. Both sides work it out the same way. Before 1.6.0, only the same version communed. The library itself declares one too: libraries that commune may serve each other's mods.

**The manifest** (payload `miracle:communion`, both directions): `Scroll` values `int 0x4D434D31`, `string` library version, `int n`, then per mod `string id`, `string version`, `boolean bound`, then `long` creation fingerprint (FNV-1a, 64 bits, over `block|entity|item|block_entity|menu <id>` lines in registration order) and `int` creation count. Since 1.6.0 it goes on: `int k`, then per mod that declares one `string id`, `string communes_since`. A reader that finds nothing after the creation count takes it as `k = 0` (a 1.5 library, which stops reading there itself).

**The judgement**, the same on both sides, in the player's words:

| finding | line |
|---|---|
| a server-bound mod the client lacks | `Missing: <id> <version>` |
| a bound mod in a version that doesn't commune | `Different version: <id> (yours <v>, the server's <v>)`; the newer of the two followed by `, which plays with <since> and newer` if it declares `communes_since` |
| a client-bound mod the server lacks | `The server doesn't have: <id> <version> (remove it to join)` |
| none of those, but different creations | `Same mods, different creations: ...` |

A refusal reads `Communion refused. Your mods and the server's don't match:`, the lines, and `No miracle today.`

**The rite.**

1. Server: a configuration task (`miracle:communion`) added after the game's optional ones (hook: `ServerConfigurationPacketListenerImpl#addOptionalTasks()V`, return) sends the server's manifest. If the server has no bound mods, the task ends at once: any client may join, vanilla included.
2. Client (hook: `ClientConfigurationPacketListenerImpl#handleCustomPayload(CustomPacketPayload)V`, head): answers with its own manifest, judges, and on findings disconnects itself with the refusal.
3. Server (hook: `ServerCommonPacketListenerImpl#handleCustomPayload(ServerboundCustomPayloadPacket)V`, head): logs the answer's verdict when it arrives (`Communion: <player> shares our faith (n mod(s))`, or `... refused: <findings>`), and the task disconnects a refused player with the same refusal. With bound mods and no answer within `communion_timeout` seconds (default 10), it disconnects with the list of mods to install (a vanilla client, or one without the library). An answer that doesn't parse is refused. Every word the client names (library, ids, versions, ranges) is cut to 64 code points, control and formatting characters and `§` replaced by `?`, before anything logs it or shows it; what the server remembers of a connection is forgotten when it leaves (configuration ended or the player removed).
4. Client (hook: `ClientConfigurationPacketListenerImpl#handleConfigurationFinished(...)V`, head): a connection that finishes configuration without ever being offered communion is *faithless* (a server without the library: vanilla, Paper, the big networks; or one with communion switched off). Since 1.10.0, the client joins it: its bound mods play alone. Nothing goes up on Telepathy while it lasts (`toServer` returns false, queued scrolls are dropped), and creative tabs get none of the things mods create. With bound mods, the log says `Communion: the server never offered it (no MiracleToolChain there); joining anyway. On their own here: ...`, and once the player is in the world (hook: `ClientPacketListener#handleLogin(ClientboundLoginPacket)V`, return) their chat gets `[Miracle] This server has no MiracleToolChain, so these mods play alone here: <ids, the library left out unless alone>. What they add isn't in this world, and what they'd tell the server stays unsaid.` With `faithless_servers = "leave"` (and before 1.10.0), the client leaves instead, with `This server doesn't offer communion (no MiracleToolChain there, or it's switched off), but these mods of yours need the same on both sides:` and the list. A connection that is offered communion is not faithless, and the next one is judged anew.

`Communion.serverMods()` (since 1.10.0, client) returns what the server this game plays on said it has (id to version), empty on a faithless server or with none. `Communion.modsOf(player)` returns what a player's game said it has (id to version), empty for a game that never answered; `Communion.has(player, id)` asks about one mod. `communion` (default `true`) in `config/miracle-toolchain.toml` switches all of it off; nothing is hooked then. `faithless_servers` (since 1.10.0, client): `"join"` (the default) or `"leave"`, as in step 4.

**Before Multiplayer** (since 1.11.0, client). When `Mods.gameplay()` (8.13) isn't empty, the first time the server list ticks in a game (hook: `JoinMultiplayerScreen#tick()V`, return), a `ConfirmScreen` takes its place: `Mods that change how you play`, the mods by id, what anti-cheats and servers' rules may make of them, and how to stop asking; `I understand, go on` shows the server list and isn't asked again that game, `Back` closes the server list (back where the player came from) and asks again next time. `multiplayer_warning = false` in `config/miracle-toolchain.toml` stops it; nothing is hooked then. Without the library, only the loader's log line (8.13) says so.

### 9.15 Event Horizon Extension

`event-horizon.jar` is a mod (id `event-horizon`, `depends = ["miracle-toolchain>=…"]`) in package `io.github.hronosin.miracle.horizon`. It has its own version number, and calls `Communion.eitherSide()` (since 1.0.1: its Telepathy copes with silence, so it binds nobody to the other side). Since 1.0.0 its API is covered by section 12 like the library's (before, everything in it was `@Experimental`). It comes in two channels (8.2): `event-horizon.jar`, stable, and `event-horizon-experimental.jar` (`channel = "experimental"`, the next minor version, `depends` also on `miracle>=1.9.0`), with everything the stable one has plus what's marked `@Experimental`, which section 12 doesn't cover. Mods using it depend on both (`depends = ["miracle-toolchain", "event-horizon"]`, or `"event-horizon@experimental"` for the experimental channel); `genesis --horizon` writes the former, and `bake`, `pray` and `scriptorium` put the jar of the channel asked for on the class path and in `mods/` when a project depends on it.

- `Vec` (immutable, doubles, the game's axes; `look(yaw, pitch)` in the game's degrees), `Quat` (unit quaternions; `yawPitch` rotates south to where an entity with that yaw and pitch looks), `Curve` (`line`, `bezier` of any order, `through`: a centripetal Catmull-Rom spline through every point; `sample`, `evenly` by arc length, `length`, `direction`, `eased`), `Ease` (0 to 0 and 1 to 1, clamped), `Noise` (seeded Perlin, 0 on whole numbers; `fbm`), `Shape` (`sphere`, `box`, `cylinder`, `cone`, `line`, `union`, `minus`; `blocks()`: every block whose center is inside), `Geodesic` (to and from `Vec3` and `BlockPos`; `Frame`: local (right, up, forward), where right of a south-facing look is west).
- `Ballistics.Body(gravity, dragUp, dragSide, gravityFirst)`: each tick, position += velocity, then gravity and drag (gravity first for `LIVING`: 0.08, 0.98, 0.91; after for `ARROW`: 0.05, 0.99, 0.99 and `THROWN`: 0.03, 0.99, 0.99; `VACUUM` has no drag). `inTicks` gives the velocity that lands on a point after exactly n ticks, `after` the point after n ticks, `aim` the first (or with `high` the last) flight time up to 400 ticks whose velocity is at most a speed. No rounding: the game's steps are summed exactly.
- `Singularity`: `look`, `ray` (blocks by collision shape, fluids ignored; entities that are pickable and not spectators for `look`), `clear` (no entity is ignored: since Event Horizon 1.1.1 that works, the game's `CollisionContext.of` refused a null one; a block hit is an immutable position), `entities` (by the middle of the body, nearest the shape's center first), `blocks`.
- `Tidal`: `push`, `set`, `pull`, `away`, `attract`, `launch`, `throwAt`, `stop`, `body`. Changes to motion are sent to clients (players' own included) the way the game marks a hit.
- `Accretion`: `boost(entity, attribute, id)` with `add`, `multiplyBase`, `multiplyTotal`, `value` (a formula, every tick; 0 removes the modifier), `when` (checked every tick), `forTicks`; transient modifiers, replaced by the same id, gone when the entity unloads. `stat(id, initial)`: objective `<namespace>.<path>`, created on first write, whole numbers clamped by `range`, `get`/`set`/`add`/`spend`/`reset`, `onChange` for changes made through it; server side; a mob's stats are reset when it dies.
- `Ergosphere`: `around(entity, radius)` or `at(level, center, radius)`, `affecting(type, filter)`, `does`, `every` (20 by default), `shape`, `forTicks`; ends with its entity.
- `Redshift`: `server()` (default) and `client()` clocks; `in`/`after`, `repeat`/`every` (`times`), `during`/`over` (progress 0 to exactly 1 over n calls); `bound(entity)`; a failing task is cancelled and logged. `cooldown(ticks)` per entity. Everything scheduled, every boost and aura, and every cooldown ends when the server stops.
- `Hawking`: `points`, `line`, `circle`, `sphere` (Fibonacci), `helix`, `curve`, `outline` (server side), and the same shapes as lists of points.
  (0.6) Particles of a mod's own: `radiation(id)` (`ns:path`, else `IllegalArgumentException`; an id made twice is refused, and so is any after the registries freeze, `IllegalStateException`) is a `Radiation`, settled on both sides (in `onLaunch()`) by `lifetime(ticks)` or `lifetime(min, max)` (each particle its own, uniformly; 20 by default; `1 <= min <= max`), `gravity` (0, floating, by default; 1 like the game's falling particles), `friction` (speed kept each tick, 0.98), `size(s)` or `size(from, to)` (blocks, 0.2), `color(rgb)` or `color(from, to)` (`0xRRGGBB` multiplied with the texture, white), `alpha(from, to)` and `fades()` (to 0), `glows()` (full brightness, whatever the light), `collides()` (stops at blocks), `animated()` (its sprites in order over its life; otherwise one at random) and `through(pipeline)` (a Lensing pipeline `like(Base.PARTICLE)`, else `IllegalArgumentException`). Size, colour and alpha go from birth to death linearly in age. At the head of `BuiltInRegistries#freeze` each becomes a `SimpleParticleType` (one that heeds the player's Particles setting) registered under its id: `get()` returns it (`IllegalStateException` before), and anything that takes `ParticleOptions` takes it, `/particle` included. On clients a provider is added at the return of `ParticleResources#registerProviders`, with the sprites the game reads from `assets/ns/particles/path.json` (the game's own format: `{"textures": [...]}` from `textures/particle/`; `scribe particle` writes a pair). The particle is a `SingleQuadParticle` drawn in the game's translucent particle layer, or, with `through`, a layer of its own: the pipeline is made at the first draw after each resource reload (`ParticleResources#reload`) and, if it doesn't compile, an error is logged and the game's layer is used until the next. `burst(level, particle, at, count, speed)`: `count` (at least 1) particles from one point, each in its own direction at about `speed` blocks a tick; `emit(level, particle, at, velocity)`: one, moving by exactly `velocity`; both server side, for every player near. `here(particle, at, velocity)`: client, one, on this screen only.
  (0.7) Particle effects in Bedrock's format (`"format_version": "1.10.0"`, `"particle_effect"`: what Snowstorm in Blockbench exports): `nebula(id)` (rules as for `radiation`, one id space for both) is a `Nebula`: `lasting(seconds)` (more than 0, else `IllegalArgumentException`; 10 by default), `get()` (a `SimpleParticleType` registered like a radiation's), `play(level, at)` (server: `emit` with no velocity) and `here(at)` (client). Each particle of the type is an emitter at that point: an invisible particle (`NoRenderParticle`) whose ticks play the effect's emitter, the particles it makes being `SingleQuadParticle`s of their own; it ends when the emitter is done, and the particles it made live on. On clients, the first emitter after each resource reload reads `assets/ns/particle_effects/path.json` (else `path.particle.json`); a missing or unreadable file is logged once per reload and nothing plays. What the file asks for that isn't played is logged once per reload, one line each. Units are Bedrock's (blocks, seconds, degrees); a tick is 1/20 s. Played:
  - Molang as for animations (9.11), with `variable.emitter_age`, `emitter_lifetime`, `emitter_random_1`…`4`, `particle_age`, `particle_lifetime`, `particle_random_1`…`4`; variables assigned by the emitter's expressions are the emitter's, and its particles read them as the emitter has them; others are each particle's own. `curves` (`linear`, `bezier` with 4 nodes, `catmull_rom` running from the second node to the one before last, `bezier_chain` with `value`/`slope` or `left_`/`right_` ones per key): set before the expressions of whoever reads them, from `input` over `horizontal_range`, clamped to [0, 1].
  - `description.basic_render_parameters`: `material` `particles_alpha` and `_opaque` (the game's opaque particle layer), `_blend` (its translucent layer), `_add` (the translucent layer's pipeline with additive blending, Lensing's way, `event-horizon:nebula_additive`); `texture` `textures/particle/<path>` is `ns:<path>` in the particle atlas (the game's atlas takes every namespace's `textures/particle/`); another folder is logged and drawn with the missing texture.
  - Emitter: `emitter_initialization` (`creation_expression` once, `per_update_expression` each tick); `emitter_rate_instant` (`num_particles` at the start of each active stretch), `_steady` (`spawn_rate` a second, while fewer than `max_particles` of its own are alive); never more than 8192 of one emitter alive, whatever the file asks; `emitter_lifetime_once` (`active_time`), `_looping` (`active_time`, `sleep_time`; `emitter_age` starts over each loop), `_expression` (`activation_expression`, `expiration_expression`): with no lifetime component, looping; a looping or expression emitter ends after `lasting` seconds at most. Shapes: `emitter_shape_point`, `_sphere` (`radius`, uniform in the ball or on its surface with `surface_only`), `_box` (`half_dimensions`), `_disc` (`plane_normal` `x`/`y`/`z` or a vector, `radius`), `_custom`; each with `offset` and `direction` (`outwards` from the shape's center, or any way for a point; `inwards`; or a vector); their expressions see the new particle's variables.
  - Particle: `particle_initial_speed` (a number: along the direction; a vector: the velocity), `particle_initial_spin` (`rotation`, `rotation_rate`), `particle_initialization` (`per_update_expression`, and `per_render_expression`, both each tick), `particle_lifetime_expression` (`max_lifetime`, 1 by default; `expiration_expression`), `particle_expire_if_in_blocks` / `_not_in_blocks` (block ids), `particle_kill_plane` (the particle dies when it crosses the plane, relative to the emitter), `particle_motion_dynamic` (`linear_acceleration`, `linear_drag_coefficient`: each tick `v += (a − drag·v)·dt`; the same for rotation), `particle_motion_parametric` (`relative_position` to the emitter, `rotation`), `particle_motion_collision` (`enabled`, `collision_radius`, `coefficient_of_restitution`: what's left of the speed into a block, bounced; `collision_drag`: speed lost a second while touching; `expire_on_contact`).
  - Looks: `particle_appearance_billboard` (`size` [width, height]; `facing_camera_mode` `rotate_xyz`/`lookat_xyz` face the camera, `rotate_y`/`lookat_y` turn about Y only, and (0.9) `direction_x`/`_y`/`_z` (that local axis along the particle's direction, by the shortest turn), `lookat_direction` (Y along the direction, turned about it to face the camera), `emitter_transform_xy`/`_xz`/`_yz` (in that plane of the emitter, turned with what it follows when its local space has `rotation`); quads fixed to a direction or a plane are turned half about Y when their back would face the camera; the direction is the particle's velocity once faster than `direction.min_speed_threshold` (0.01; slower, it keeps the last), or `direction` `{"mode": "custom", "custom_direction": [...]}`, or `particle_motion_parametric.direction` (parametric particles' velocity is their step a tick); not square (0.9): facing the camera, a square of the long side turned about it by acos(short/long), which is exact seen from the camera; fixed to a direction or a plane, a row of round(long/short) squares (at most 32) along the long side, each with its slice of the picture, exact when one side is a whole number of times the other; spin (`rotation`) turns it in its plane before that; `uv` with `texture_width`/`_height` and `uv`/`uv_size` in their pixels, or `flipbook` with `base_UV`, `size_UV`, `step_UV`, `frames_per_second`, `max_frame`, `stretch_to_lifetime`, `loop`), `particle_appearance_tinting` (`color` as `[r, g, b, a]` 0 to 1, `"#RRGGBB"`, `"#AARRGGBB"`, or a gradient by `interpolant`, its stops a map of numbers to colours or a list spread over 0 to 1), `particle_appearance_lighting` (lit by the world; without it, full bright, as Bedrock draws them).
  - (0.8) On an entity: `play(entity)` (server: to every player within 64 blocks of it, by the library's Telepathy on channel `event-horizon:nebula`: the nebula's id, the entity's network id, play or stop; a client that doesn't know the nebula or doesn't see the entity ignores it), `stop(entity)` (server), `here(entity)` and `stopHere(entity)` (client, this screen only); `play(entity)` or `stop(entity)` on a client is an `IllegalStateException`. The emitter follows the entity: where it stands each tick is the entity's position, its turn the entity's body turn (`yBodyRot`; for other entities their Y rotation); it ends (expiration events and all) when the entity is removed or with `stop`, and `lasting` doesn't bound it. A looping or expression effect already playing on that entity isn't started again by `play`; one that plays `once` is, each time. `emitter_local_space`: `position` (its particles are placed each tick from where the emitter is now, relative to it; they don't stop at blocks), `rotation` (with `position`: turned with the entity's body, local +z ahead), `velocity` (particles not in local space start with the entity's speed added). `emitter_shape_entity_aabb`: uniform in the entity's box (on its faces with `surface_only`), `outwards` from its center; following nothing, a point. A jump of more than 16 blocks in one tick is a teleport, not travel.
  - (0.8) Events (`"events"`: name → what it does): `expression` (run in the frame of whoever fires it), `particle_effect` (`effect`, `type` `emitter` (an emitter where the firer is), `emitter_bound` (one following what the firer follows, or where it is), `particle` (one particle of that effect), `particle_with_velocity` (one, moving as the firer moves); `pre_effect_expression` runs in the firer's frame first, and the variables it assigns are handed, by name, to the new effect's emitter before its `creation_expression`), `sound_effect` (`event_name`: a sound of the game's or a mod's `sounds.json`, `minecraft:` if it has no namespace; Bedrock's own names (`random.pop`) aren't Java's and are logged once per reload), `log` (to the log, as the nebula's), `sequence` (each in order) and `randomize` (one, by `weight`); in that order. `effect` is a nebula's id, or the `description.identifier` of a nebula's file (looking that up reads every nebula's file, once per reload, saying what each lacks), or else a particle type of the game's (`minecraft:flame`: one particle, with the firer's velocity for `particle_with_velocity`); anything else is logged once per reload. Events making effects whose events make effects stop 8 deep, logged once. Fired by `emitter_lifetime_events` (`creation_event`, `expiration_event`, `timeline` (seconds into each loop), `travel_distance_events` (blocks travelled, once each), `looping_travel_distance_events` (every `distance` blocks)), `particle_lifetime_events` (`creation_event`, `expiration_event` however it dies, `timeline` by its age), and `particle_motion_collision`'s `events` (`event` and `min_speed`, 2 by default: on hitting a block at least that fast, with the speed it hit at). Each takes one name or a list; a name not in `events` is logged.
  - That is every component in Bedrock's documentation of the format; a component not listed here, or a facing mode Bedrock doesn't have, is logged and left out. `emitter_rate_manual` makes nothing by itself: its particles come from other effects' `particle` events.
- `Spaghettification`: `stretch` (at once or eased over ticks), `restore`, `factor`: a `SCALE` modifier with id `event-horizon:spaghettification`.
- `QuantumFoam` (0.2): streams are `Foam`s (a `java.util.random.RandomGenerator`; xoroshiro128++): `random()` (per thread, securely seeded), `seeded(seed)`, `keyed(seed, key...)` and `of(level, key...)` (the same for the same seed and key, whatever was drawn before; `fork(key...)` keys further from where a stream started), `from(RandomSource)`. Key parts: strings, whole numbers (1 and 1L are the same), other numbers, booleans, characters, UUIDs, enums, `Vec`s, int arrays, entities (by UUID) and block positions; anything else is refused. A world's streams start from the first 8 bytes of SHA-256 of `"event-horizon:quantum-foam:" + seed`, never from the seed itself. On `Foam` and, for `random()`, statically: `chance`, `maybe`, `between` (whole numbers: both ends included), `oneOf`, `pick`, `sample` (distinct), `shuffled`; on `Foam`: `gaussian`, `direction` (uniform on the sphere), `inside(shape)` (uniform, empty after 4096 misses), `roll(pool)`. `pool()` / `pool(id)` (named pools are unique and listed by Telescope): `add(item, weight)`, `add(pool, weight)`, `nothing(weight)`; weights from 0 up; `roll` (null for nothing or an empty pool), `roll(n)` (nothings left out), `chanceOf`, `outcomes`. `bag(items)`: every item once per round, never the same item twice in a row across a reshuffle. `pity(p)`: each miss raises the next try's chance by a step chosen so the long-run rate is exactly p, a hit starts over; streaks per owner (entities by UUID), forgotten when the server stops; `longest()` is the most tries it can take. `somewhere(level, center, radius)`, through `Singularity.somewhere`/`standable`: a sturdy top below, no collision and no fluid in the two blocks above, loaded chunks only.
- `Penrose` (0.2): `number(id, base)` (with `range(min, max)`, the owner's bounds), `flag(id, base)`, `choice(id, base)` declare a value, once per id (`namespace:path`); the declaring mod is its owner. `touch(id)` or `touch(id, contextType)` changes a value by id, declared or not yet (layers wait), with `when` (all must hold), `priority` (for `set`), `by(modId)` (default: the mod whose code calls, by its jar), then `add`, `multiply` (numbers or formulas of the context), `clamp`, `set`; each returns a `Layer` (`remove()`). A layer with a context type applies only when the value is read for a context of that type. Numbers: `range(clamp((base + Σ adds) × Π factors))`, base = the winning `set` or the declared base (or, for `apply(base, context)`, the given one); adds and factors are applied in order of mod id, then amount, then the order the layers were made in, so any load order gives the same bits. `set`: the highest priority wins, each mod's last `set` at a priority counts; different values at the same top priority are a conflict and nobody wins (the base stays). Clamps intersect; ranges that don't overlap are a conflict and none of them applies. Choices take only `set` of their type. A layer of the wrong kind or type, a condition or a formula that throws, doesn't count. Conflicts are logged once each (`[Event Horizon] Penrose: ...`) and never thrown; `conflicts(context)` and `explain(context)` show them. Values are read with `get`/`getAsDouble`/`getInt`, with or without a context; without one, numbers with only unconditional constant layers are cached until a layer changes (or, since 1.45, something that settles ties does). (With MiracleLoader 1.45) ties between sets are settled by 8.43's rules: `touch(id).suggest(x)` and `insist(x)` (numbers, flags, choices), `touch(id).yieldTo(mod)` (the sets made from it step out of a tie with that mod), the owner's `Number.merge(MAX | MIN | MEAN)` and `Choice.merge(ANY | ALL)` for flags or `UNION` for a choice of lists or sets (a choice whose base is a `List` or `Set` takes any `List` or `Set`); a tie nothing settles is the conflict above, its message ending with where the player picks.
- `Telescope` (0.2): `/horizon` for permission level 2: `values`, `why <id>` (for the command's entity: `execute as`), `dice <rolls> <pool>`, (0.3) `bridges`, and (with MiracleLoader 1.45) `ties`: `Ties.report()`, every tie settled so far (RGCT's, Blessings', Penrose's) and what settled it, then those still open (8.43).
- `Wormhole` (0.3): `to("<id>")` or `to("<id> >= <version>")` makes a bridge from the calling mod; `open(className)` runs it once, if the other mod is there and new enough: the class is loaded by the caller's class loader only then, MUST be a `Runnable` with a public constructor that takes nothing, and is run at once. Returns true if it ran; false if the other mod is missing or too old (`CLOSED`: nothing loaded) or the bridge failed (`FAILED`: not found, not a `Runnable`, a linkage error, or anything it threw; logged with the first lines of the stack, never rethrown). A second `open` on one bridge is an error. Opening a bridge to a mod not in the caller's `entangles` works, with a warning once. `possible()`, `state()`, `why()`, `bridges()`. Services: `offer(id, service)` (`priority(n)`, `withdraw()`), `seek(id, type)` (the offers that are a `type`: the highest priority wins; different offers tied at the top are a conflict, logged once, and nobody wins: empty), `all(id, type)` (highest priority first, then by mod id). `report()` is what `/horizon bridges` shows.
- `Lensing` (0.3): GLSL comes in two dialects: *classic* (1.21.11 to 26.2: `#moj_import`, `in`/`out` without locations) and *separate* (26.3 on: `#include`, `#extension GL_ARB_separate_shader_objects : require` after `#version`, raised to at least 330, and `layout(location = N)` on every top-level `in` and `out` of `.vsh` and `.fsh` files). On clients, every shader file the game loads from a namespace other than `minecraft` (stages and, separately loaded or imported, includes) is translated to the running version's dialect (logged once per file); a file already in it is left as it is, and classic to separate and back gives the same text. Added locations are numbered in declaration order, separately for `in` and `out`, skipping numbers already written; for classic, locations on `in`/`out` are removed. Function parameters, block comments and anything inside braces are left alone; only syntax is translated. `translate(source, dialect, stage)`, `dialectOf`, `dialect()` (of the running game). Post effects: `add`, `remove`, `clear`, `forTicks` on a `ServerPlayer` use the game's own per-player list from 26.3 on (sent to the player, saved with them; `add` is false if it was already there); before 26.3 they return false (said once in the log). `here(id)`, `hereForTicks`, `clearHere`, `showing()` on clients, any version: from 26.3 the effect joins the player's list and stays when the server changes it (a hook on `LocalPlayer#setActivePostEffects`); before, it takes the game renderer's one slot. Hooks: `ShaderManager#loadShader` (and from 26.3 `loadInclude`), clients only.
  (0.4) Uniforms from code: `uniform(effect, name, DoubleSupplier | Supplier<float[]> | float...)`, `clearUniforms(effect)`. A uniform named in a block of a pass of that effect's `post_effect` JSON takes its value from code, worked out before each frame the pass is drawn (render thread); the block's other fields keep the JSON's values. When a block's bytes change, it gets a new buffer (the game's are read-only), laid out by std140 in the JSON's field order, padded to 16 bytes: `float`, `int` (rounded), `vec2`, `vec3`, `vec4`, `ivec3`, `matrix4x4` (column by column); other types are refused. If that machinery fails once, it stops (logged) and the JSON's values stay. `std140(fields, values)` and `Field` are public. `screenEffectScale()`: the player's "Distortion Effects" setting, 0 to 1 (1 outside a client). (0.4.1) `backend()`: what the game actually runs once started, `"opengl"` or `"vulkan"`, from the packages of the GPU device's classes; `"unknown"` before there is one, `"none"` off a client.
  (0.5) Pipelines: `pipeline(id)` (`ns:path`, else `IllegalArgumentException`) is a `Pipeline` with shaders `ns:core/path` (vertex and fragment: `assets/ns/shaders/core/path.vsh`, `.fsh`, translated like any other), settled by `like(Base)` (`CUTOUT`, the default, `TRANSLUCENT`, `EYES`: the game's `entityCutout` (1.21.11: `entityCutoutNoCull`), `entityTranslucent` and `eyes`; (0.6) `PARTICLE`: the pipeline of the game's translucent particle layer, for `Radiation.through` only, `draw` refuses it), `blend(Blend)` (`OPAQUE`, `TRANSLUCENT`, `ADDITIVE`; default: the base's; since 0.6, `ADDITIVE` doesn't write depth, like the game's `eyes`: light hides nothing behind it, and what's drawn after it (clouds, weather) may be drawn over it), `cull(boolean)` (default: the base's) and `shaders(vertex, fragment)`. `draw(being, pipeline)` draws a `sculpted()` being through it. On the render thread, the first time after each resource reload that such a being is drawn, the pipeline is made (once): a copy of the base's render pipeline, with location `ns:pipeline/path`, these shaders and, if set, this blending and culling; on 26.x the copy goes through the pipeline class's own constructor, each parameter from the next field that fits it (`LensingCopy`), on 1.21.11 through a subclass. If the device can't compile it, an error is logged and, until the next reload, the being is drawn with the base's own render type. A render type per texture: the base's setup (`Sampler0` the texture; lightmap, overlay, crumbling and outline for `CUTOUT` and `TRANSLUCENT`, sorted for `TRANSLUCENT` and `EYES`) with this pipeline. On 26.4 (where pipelines are asked for by stage, compiled for a subpass, and blend functions live beside colour targets) this works since Event Horizon 1.1.2; 1.1.1 and before drew the game's way there. The shaders get what the base's pipeline gives: its vertex format, samplers, uniforms and defines.
  (1.1.2) Improved transparency: with that video setting on, the game from 26.3 on draws what's see-through in three stages (`OitStage`: `DEPTH_BOUNDS`, `TRANSMITTANCE`, `ACCUMULATE`), each with its own pipeline. A pipeline drawn see-through (any base but `CUTOUT`, or a `blend` set, and not `OPAQUE`) has three more, made with it: copies of the game's pipelines for those stages (a see-through `CUTOUT` takes `TRANSLUCENT`'s), at `ns:pipeline/path/oit_<stage>`, with these shaders and culling, the stage's own blending and depth, the base's defines under the stage's (`OIT_ADDITIVE` added for `ADDITIVE`), and every bind group the base has. If one of the three doesn't compile, an error is logged and the game's own three are drawn with while the setting is on; without it, the pipeline is as it was. An `OPAQUE` particle pipeline draws with the solid particles from 26.3 on. Every fragment shader of a mod's under `shaders/core/` gets an ending for the stages as it loads (26.3 on), all of it under `#ifdef OIT`: its `main` and its outputs are renamed (`lensing_`), and a new `main` hands the colour at location 0 (a `vec4`, or a `vec3` taken as solid) to `minecraft:oit.glsl`: its alpha to `executeAlphaOnlyPhase`, or the colour through `sampleColorForAccumulation`. Below 0.01 alpha a fragment is discarded; `ADDITIVE` adds the colour whole whatever its alpha, as without stages. `#line` keeps the compiler's line numbers. A shader that includes `minecraft:oit.glsl` or names `OIT...` in a directive is left as it is. A function of the mod's named like one of the game's there doesn't compile in the stages. Nebulae with `particles_add` use the game's shader, which weighs light by alpha in the stages only: softer edges with the setting on.
  (0.4) A broken effect: when a post effect outside `minecraft` fails to load (26.3: a compilation error), the game's recovery (a resource reload without packs, which ends in a crash for a mod's resources) is skipped: the effect stays off (the game remembers the failure until resources reload), logged once. Before 26.3 the game itself only logs a shader that doesn't compile and draws nothing. Hooks: `ShaderManager#getPostChain`, `#tryTriggerRecovery`, `PostPass#addToFrame`.
- `Quasar` (experimental channel, 1.1): lights drawn through the game's own light, client side only; the world's light (the light engine, spawning, growth) is not changed. `light(id, level)` (both sides, in `onLaunch()`; `ns:path`, level 0 to 15, an id made twice: `IllegalArgumentException`) is a `Light`: `flicker(levels)` (smooth noise, at most that far either way), `pulse(ticks, levels)` (a sine, `ticks >= 2`), `blink(on, off)` (ticks, each at least 1: level 0 while off), `fade(in, out)` (ticks: from 0 up to full after it starts, down to 0 after it stops), `reach(blocks)` (falloff per block = level / blocks; 1 by default), `shine(f)` (its level is `f(seconds since it came on)`, in place of level, flicker, pulse and blink; fade still applies); where it glows: `held(itemIds...)` (any entity holding one in either hand, or an item entity of one; ids `ns:path`), `whenever(test)` (any entity within 64 blocks of the camera the test is true for; a test that throws is logged and dropped), `on(entity)`/`off(entity)` (server), `at(level, where)` (server; a `Spot`, until `off()`), `here(entity)`/`stopHere(entity)`/`here(where)` (client, this screen only). The server tells each player the whole set of lights within 64 blocks of them, every 5 ticks when it changed and every 100 regardless, on channel `event-horizon:quasar`; lights end with their entity, with `off`, and when the server stops; a client forgets them all when its world changes. At a block, a light gives `level now × fade − distance × falloff` (distance from the light, at the middle of its entity or at its spot, to the block's middle), rounded, 0 to 15; the brightest light wins, and the result counts only where it's brighter than the block light the game had. It's applied to the game's packed light for drawing (26.2+: `LightCoordsUtil.getLightCoords`; 26.1: `LevelRenderer.getLightCoords`; 1.21.11: `LevelRenderer.getLightColor`, the four-argument form, which the others call) and to `EntityRenderer.getBlockLightLevel`, both on the way out. When a light moves to another block or its whole level changes, the sections within its reach (old and new) are marked to be drawn again.
- `Jet` (experimental channel, 1.2): a `Spring.Flow` (9.11) for `Creation.fluid(name, Jet::new)`: a fluid that falls up. A flowing block of it is a full (rising) column where the block below is of it, else one level less than its best neighbor beside it (sources and columns count as 8), gone at 0; it becomes a source where two sources are beside it, the block above is sturdy below (or a source of it) and its spring is `infinite`. Each tick it fills the block above if that is air, replaceable and empty of fluid (washed away as by water), or less of it; failing that, the four beside it with its level less its drop-off. No looking ahead for the way up. For entities every state of it is 1 high (`getHeight`); its look keeps its levels (`getOwnHeight`). Drawn upside down (clients, since 1.2.1): while `FluidRenderer#tesselate` draws a jet (head and return, per drawing thread), its calls to `BlockPos#above` and `below` swap, as does `above` in the renderer's `getHeight(BlockAndTintGetter, Fluid, BlockPos, BlockState, FluidState)F`, and `CardinalLighting#up` and `down`; every corner (`FluidRenderer#vertex(VertexConsumer, F, F, F, I, F, F, I)V`, head) is mirrored in the middle of its block and held until its face's four are in, then given back to the game in the order 0, 3, 2, 1, so the face still looks out. On 26.4 faces are whole (`addFace`, head): their corners at `1 - y`, the second and fourth swapped, `UP` and `DOWN` swapped. On 1.21.11 (`LiquidBlockRenderer`): the same swaps, the shade asked of the level (`BlockAndTintGetter#getShade(Direction, Z)F`) for the opposite vertical direction, corners through its `vertex(VertexConsumer, F×8, I)V`. An entity in it gains up to 0.1 a tick of upward speed, to at most 0.5, and its fall distance is reset. On 26.4, through a fallback, a column is a full flowing state.
- `Dilation` (experimental channel, 1.2): time at its own speed, server side. `around(level, Vec3 | BlockPos, radius, factor)` (a sphere, from the block's middle), `around(entity, radius, factor)` (following the entity, not touching it), `of(entity, factor)` are `Bubble`s: `lasting(ticks)` (forever by default), `end()`, `active()`, `factor()`; a factor below 0 or NaN is `IllegalArgumentException`, above 8 is 8. `factorOf(entity)`, `factorAt(level, pos)`: all bubbles merged, Penrose's way (multiplied by mod id, then as made; 1 with none; players are always 1). What it touches: entities other than players (`ServerLevel#tickNonPassenger(Entity)V`, head: a factor's whole ticks owed are run, the extra ones from the hook, or the tick is skipped), block entities on the server (`Level#tickBlockEntities()V`, the call to `TickingBlockEntity#tick()V` wrapped: the same, by position), and random block ticks (`ServerLevel#tickChunk(LevelChunk, I)V`, the call to `BlockState#randomTick(ServerLevel, BlockPos, RandomSource)V` wrapped: whole ticks, and the fraction by chance). Fractions owed are kept per entity and per block entity ticker (weakly). Scheduled block and fluid ticks keep the world's time. Bubbles end with `end()`, their ticks, their entity, and the world.
- `Chirp` (0.3): sounds by id, nothing registered: `play(level, at, id[, volume, pitch[, source]])` and `play(entity, id[, volume, pitch])` from a place for everyone near; `to(player, id[, volume, pitch])` (master) and `music(player, id)` (music) for one player, at their position; `here(id[, volume, pitch])` on the client, for this player only; `event(id)`.

### 9.16 Joshua (since 1.27.0)

`Joshua` (alias `TickRate`): the whole game faster, slower or standing still for a while, through the game's own tick rate manager (what `/tick rate` and `/tick freeze` change). `rate(factor, ticks)` (factor above 0 and finite, else `IllegalArgumentException`) and `standStill(ticks)` (as `/tick freeze`: everything but players stops) return a `Decree` (`end()`, `active()`, `left()`); `ticks` at least 1, else `IllegalArgumentException`. `factor()` is the merged factor now (0 while one stands still). Calls are checked like Omens' (9.3).

- **Merge rules**, as Blessings' and Penrose's: the rate is `clamp(base × Π factors, 1, 10000)`, factors multiplied in mod id order (then in the order they were made), so it's the same whatever order mods asked in; any `standStill` freezes the game, whatever the rates.
- The base is the game's rate when the first decree began; a rate an operator sets while decrees last becomes the base (logged).
- After each server tick (`MinecraftServer#tickServer(BooleanSupplier)V`, return), every decree's ticks go down by one (a decree lasts its ticks as the server runs them, frozen or not), ended ones go, and the rate and freeze are set when they differ from what the decrees say. When none is left: the base back (unless the rate isn't the one the decrees set: then whoever set it keeps it), and the game thawed if a decree froze it. Decrees end with the world (`MinecraftServer#stopServer()V`, head).

### 9.17 Sacraments (since 1.30.0)

`Sacraments` (alias `Uses`): what the game does with things besides holding them. Fabric API's content registries (fuel, composting, flammable, strippable, tillable, flattenable, oxidizable), NeoForge's data maps and item abilities: seven sacraments, one class.

| call | what |
|---|---|
| `fuel(thing, ticks)` | an item burns `ticks` in a furnace (a smoker and a blast furnace: as every fuel there); 0: not a fuel |
| `compost(thing, chance)` | an item goes into a composter as a layer with `chance` (0 to 1), always into an empty one; 0: not compostable |
| `flammable(thing, catches, burns)` | a block's two fire odds (`FireBlock#getIgniteOdds(BlockState)I` and `getBurnOdds(BlockState)I`, return); 0 and 0: not flammable |
| `strip(from, to)` | an axe makes `from` into `to`, with the properties they share (`Block#withPropertiesOf`) |
| `till(from, to)` | a hoe makes `from` into `to`'s default state, with air above and a face other than the bottom |
| `flatten(from, to)` | a shovel, the same way |
| `wax(from, to)` | a honeycomb makes `from` into `to` (properties kept), an axe `to` back into `from` |
| `weather(from, to)` | (since 1.33.0) a block of copper's kind (`WeatheringCopper`) ages from `from` into `to` as copper does; an axe scrapes `to` back into `from`, lightning to where the ageing began |

- A thing is an id (`String`, `"stick"` meaning `"minecraft:stick"`; not an id: `IllegalArgumentException`) or a `Supplier` of an `ItemLike` (items) or a `Block` (blocks), a `Relic` included. Each is looked up the first time a value is needed after a call; an id the game doesn't have is warned about once (`MiracleToolChain: Sacraments: there's no item <id>; what was said of it is ignored`) and skipped. Negative ticks or odds, a chance outside 0 to 1 and a null `to`: `IllegalArgumentException`. Calls are checked like Omens' (9.3).
- **Merge rules.** Per thing, a mod's last call is its word. Mods that disagree: the first by mod id stands, and each disagreement is warned about once (`MiracleToolChain: <a> and <b> disagree on the <what> of <thing>: <x> and <y>. <a>'s stands (the first by mod id, so load order doesn't matter)`). A sacrament's word replaces vanilla's for that thing, whichever way.
- **From 26.3** (fuel and compost are item components, tools' uses block transformers):
  - As `DataComponentInitializers#runInitializers(HolderLookup$Provider)Ljava/util/Map;` returns (on every data load), each item with a word gets `cooking_fuel` = a constant burn time and the game's `cooking/speed_default` multiplier, or none for 0; and `compostable` = a component object of its own (a constant 1 layer), or none for 0.
  - `ComposterBlock#addLayer` (head): with one of those components, the chance is rolled (a layer always at level 0) and the argument becomes a component of 1 layer or 0.
  - `BlockTransformer#transformBlock(UseOnContext)` (head): when the transformer is the registry's `axe` (strip, then unwax), `hoe` (till), `shovel` (flatten) or `honeycomb` (wax, 26.4 on) and the clicked block has a word, a transformer of one transform runs instead: the first of the game's own transforms with the particle of that use (none; wax off; wax on), else its first, copied with a block state provider giving our result (or nothing: the block isn't `from` any more, or tilling/flattening without air above). Its result is returned; on `PASS` the game's own runs. `HoneycombItem#getWaxed(BlockState)` (return) gives ours too. Since 1.34.0, when none of ours took it and libraries gave transforms for that tool (`Vicar.transform`) that the transformer doesn't hold yet, a transformer of its transforms followed by those runs instead of it: the libraries' in mod id order, each mod's in the order given, whatever the load order; it is made again when the registry's transformer or the libraries' words change.
  - (1.35.0) `RegistryLoadTask$PendingRegistration#loadFromResource(Decoder, RegistryOps, ResourceKey, Resource)` (return; every entry a server or a client reads from its packs, so a world's load, not `/reload`): for a block transformer, the libraries' transforms for its tool (axe, hoe, shovel) are added after its own (as Fabric 0.170.0 adds its mods' there), then the passes of `Vicar.transformers` run over the list, in the order libraries asked; if the list changed, the registry holds a transformer of it. The source: a pack whose `PackSource` isn't `BUILT_IN` is a datapack's (`DATA_PACK`); a built-in one is a mod's (`MOD`) when it's one MiracleToolChain adds (`miracle/<mod id>`, or a library's book), else the game's (`GAME`). The libraries' transforms given at the load aren't added again as the transformer is used; later ones are. Unlike Fabric, the entry keeps its known-pack info: a client with the same mods makes the same transformer from its own packs, a vanilla client keeps the game's.
- **Before 26.3** (a fallback for 1.21.11, 26.1 and 26.2): `FuelValues#isFuel`, `burnDuration` and `fuelItems` (return) answer for things with a word; the composter's `COMPOSTABLES` gets them (put, or removed for 0) after `BuiltInRegistries#freeze` and after `ComposterBlock#bootStrap`; fire as above; `AxeItem#getStripped` and `HoneycombItem#getWaxed` (return), and the result of the `BiMap.get` in `AxeItem#evaluateNewBlockState` (unwax) and of the `Map.get` in `HoeItem#useOn` (a pair of `onlyIfAirAbove` and `changeIntoState`) and `ShovelItem#useOn`.
- Both sides read their own words: a mod using it belongs on both.
- **Since 1.31.0**, "a mod's last call" is per thing as the game resolves it: an id and a supplier of the same item are one thing, and the later of a mod's calls on it counts.
- **Weathering** (since 1.33.0): `WeatheringCopper#getNext(Block)` and `getPrevious(Block)` (return) give ours for blocks with a word, and `getFirst(Block)` (return) goes back through ours and the game's (a loop of words ends where it began); every copper block, door, statue, chest and lightning asks through them. A block's states learn whether they tick at random as they're made, before words on ids can be resolved: until the game's registries freeze (`BuiltInRegistries#freeze`, return; 26.4: the game's `BuiltinRegistryBuilder#freeze`) the hooks give the game's answers, and then every block with a word has its states' caches made again (`BlockState#initCache`), as does a word said later. From 26.3 an axe scrapes by a transformer of its own (strip, then scrape, then wax off, as the game's axe; the particle `scrape`); before, `AxeItem` asks `getPrevious`. Two blocks ageing into one: the axe (and `getPrevious`) gives the first by id, warned about once (`MiracleToolChain: Sacraments: <a> and <b> both have <c> as their weathered stage; an axe makes it <a> (the first by id)`); since 1.33.0 waxing's way back is chosen the same way. No tags (`a tag doesn't age: name each block`).
- **Tags** (since 1.32.0): an id beginning with `#` names a tag (`"#minecraft:logs"`; the rest not an id: `IllegalArgumentException`), as the subject of `fuel`, `compost` (item tags), `flammable`, `strip`, `till` and `flatten` (block tags); not of `wax` (an axe must know what to scrape a block back into), and never as `to` (`<call>(<from>, "#<tag>"): into one block, not a tag`). A word on a tag is a word on each thing in it, asked of the game's bound tags each time the value is needed (`Holder#is(TagKey)`): a datapack and `/reload` change it, and before the tags are bound a tag holds nothing. Per mod, its word on the thing itself beats its words on tags holding it, and of those the latest counts; between mods, the merge rules above, a disagreement named by the thing. From 26.3, items' components are made before the new tags are bound, so words on tags are settled as each item's components are bound (`Holder$Reference#bindComponents(DataComponentMap)`, head: the map gets what stands, after the tags are applied); before 26.3, fuel asks the tags at each question, and the composter's table is rebuilt (the entries it changed before restored first) after the server applies its tags (`ReloadableServerResources#updateComponentsAndStaticRegistryTags`, `updateStaticRegistryTags` on 1.21.11), at startup and on every `/reload`.

**`Vicar`** (since 1.31.0): the Sacraments for a library standing in for another API (Embroidery, 8.28), not for mods.

| call | what |
|---|---|
| `Vicar.prepare(rgct, names...)` | in `transform()`: the hooks of the sacraments named by their `Sacraments` method (`fuel`, `compost`, `flammable`, `strip`, `till`, `flatten`, `wax`, `weather`; another: `IllegalArgumentException`), each installed once however many ask (MiracleToolChain's own Prophecy included); the calling library may then speak |
| `Vicar.components(rgct, pass)` | in `transform()`: `pass.accept(map, registries)` each time `DataComponentInitializers#runInitializers` returns (the hook of `fuel` and `compost`, installed once), before the Sacraments are applied; passes in the order asked |
| `Vicar.of(modId)` | speaking for a loaded mod (another: `IllegalArgumentException`); the caller is checked as 9.3 (prepared at startup) |
| `fuel`, `compost`, `flammable`, `strip`, `till`, `flatten`, `wax` | as `Sacraments`', the things the game's own objects, each one thing however often named (`Sacraments.Held`), signed with the mod's id |
| `weather(from, to)` | (since 1.33.0) as `Sacraments.weather`; the blocks' states told again whether they tick |
| `transformers(rgct, pass)` | (since 1.35.0) static, in `transform()`: `pass.pass(key, transforms, source, lookup)` for each block transformer the game loads (26.3 on): its `ResourceKey`, its transforms as a mutable `List<Object>` (the libraries' for its tool already after its own), `Vicar.Source` (`GAME`, `MOD`, `DATA_PACK`), and a `HolderGetter.Provider` over the registries being loaded; the passes in the order libraries asked. Nulls refused (`Vicar.transformers(null, ...)`, `Vicar.transformers(..., null): a pass`). Anything but the game's block transforms left in the list is refused as the transformer loads, naming it |
| `transform(tool, data)` | (since 1.34.0) one of the game's block transforms (a `BlockTransformer.BlockTransformData`, 26.3 on) more for `"axe"`, `"hoe"` or `"shovel"`; anything else refused (`Vicar.transform("pickaxe", ...): axe, hoe or shovel`; `...: one of the game's block transforms`); before 26.3, `UnsupportedOperationException`. `prepare` with `"transform"` (the tools' hook) |
| `flammable(tag, ...)`, `strip(tag, to)`, `till(tag, to)`, `flatten(tag, to)`, `forgetFlammable(tag)` | (since 1.32.0) a `TagKey<Block>`, as a `"#..."` id (a tag of another registry: `IllegalArgumentException`) |
| `forgetFuel`, `forgetCompost`, `forgetFlammable` | the mod's word on the thing taken back: the others', or the game's, stands |
| `Vicar.flammability(block)` | what stands, `{catches, burns}`, or null where no mod spoke |

## 10. Templates

`miracle genesis <name> --template <t>` writes one of these as the mod's class. Each MUST compile against every supported unobfuscated version and bake for every supported obfuscated one without fallbacks. In the template sources `__PACKAGE__`, `__CLASS__` and `__ID__` are replaced with the project's package, class and id.

| template | after | behavior | commands | settings (`config/<id>.toml`) | other files |
|---|---|---|---|---|---|
| `aura` | RWBY | each player's Aura soaks up hits smaller than what's left of it (the hit is cancelled and the Aura drained); a hit as big or bigger breaks it and lands, and the Aura regenerates once the player has been calm long enough | `/aura` | `max_aura` 20, `regen_per_second` 1, `calm_seconds` 5 | |
| `stylish` | Devil May Cry | a style meter from D to SSS: damage dealt earns points (double against a different kind of mob than last time), kills a bonus; taking a hit drops a rank; points drain every second; the rank shows above the hotbar when it changes | `/style` | `decay_per_second` 4, `kill_bonus` 15 | |
| `zandatsu` | Metal Gear Rising | killing a non-player while sneaking restores full health; a blow that would kill a player is cancelled, leaving 2 hearts, once per cooldown ("Nanomachines, son.") | `/nanomachines` | `nanomachine_cooldown_seconds` 300, `zandatsu_heals` true | |
| `you-died` | Dark Souls | `YOU DIED` title with the player's death count; `VICTORY ACHIEVED` for everyone when a player kills the Wither, the Ender Dragon, the Warden or an Elder Guardian; a "Praise the Sun" greeting | `/deaths` | `praise_the_sun` true | `config/<id>-deaths.txt`: `name=count` per line |
| `grace` | Elden Ring | a greeting title on joining; messages left on the ground, shown above the hotbar to players within reach; `GREAT ENEMY FELLED` for the same bosses | `/message <text>`, `/appraise` | `greeting` "Rise, Tarnished.", `message_reach` 3 | `config/<id>-messages.txt`: `dimension\|x\|y\|z\|appraisals\|author\|text` per line |

State other than these files is kept in memory and resets when the server restarts.

## 11. Supported game versions

| version | obfuscated | status |
|---|---|---|
| 26.4 | no | since 1.21.1, through fallbacks (6.4) for what 26.4 changed: built-in registries filled by a `BuiltinRegistryBuilder`, renderers, screens and particle providers as client registries, command trees that take only the game's own argument types (Brigadier's are made the game's: `StringArgumentType` is `StringArgument`, the numbers and booleans alike, and a mod's own suggestions are asked of the server), permission levels in `CommandPermissionLevels`, spawn eggs as `spawns(type)`. Lensing's pipelines draw there since Event Horizon 1.1.2, improved transparency included. Client and dedicated server run |
| 26.3 | no | primary (what the library is written against); everything in section 9 checked; client and dedicated server run, client also headless in tests, multiplayer included |
| 26.2 | no | checked; client and dedicated server run |
| 26.1, 26.1.1, 26.1.2 | no | checked (every library and example reference present); 26.1.2's client runs, headless, the whole trial included |
| 1.21.11 | yes | baked; client (through Prism, and headless in tests, multiplayer included) and dedicated server run |

Every game method named in section 9 has the same name and descriptor in all of them but 26.4, where the library's fallbacks stand in. A new version is supported once the library bakes (or checks) against it without holes; if a future version renames something, the library gets a fallback for it (6.4), and mods using the library need not change.

"Run" above means started with the loader and mods and exercised. "Headless" means the real client with software OpenGL and no window (26.x: SDL's offscreen driver; 1.21.11: Xvfb), started straight into a world with `--quickPlaySingleplayer` or onto a local server with `--quickPlayMultiplayer`, a test mod pressing keys, throwing things and forging packets from inside: new blocks load in chunks, items and spawn eggs show in their tabs with their names, entities spawn, save, take hits and are drawn by the renderers they asked for, block entities tick, keep their items and progress across a server restart and drop their contents, menus open from a right click and from the server with the screens and captions they asked for (checked in screenshots), block entities are drawn with the items they enshrine and by `Altarpiece`s, sculpted mobs are drawn from their Blockbench models and play their animations (checked in screenshots, idle and frozen mid-swing), new mobs spawn by themselves through the game's own spawner, keys save and fire, messages go both ways, forged batches are caught, and Communion lets matching games in and turns away the rest (a missing mod, an extra one, no library at all, a server without it) with the right lines. What needs eyes (textures, titles, meters) still wants a person.

## 12. Versioning and stability

The loader, the toolchain and the library share one version number, `MAJOR.MINOR.PATCH`. Since 1.0.0 it's semantic versioning, and this is the promise:

- **Within 1.x nothing that's API breaks.** A mod built against 1.m runs on every later 1.x, and one written for 1.m compiles against every later 1.x, unless it used what's excluded below. Removing or changing API waits for 2.0.
- **Deprecation first.** API on its way out is marked `@Deprecated` (with what to use instead) for at least one minor release before 2.0 may remove it.
- **Minor releases** add; **patch releases** fix. A fix MAY change behavior that was plainly a bug (a crash, a wrong value), and its notes say so.

What's API:

- Java: every public type, method and field of `io.github.hronosin.miracle.api` and `io.github.hronosin.miracle.rgct` (MiracleLoader), and of `io.github.hronosin.miracle.toolchain` (the library), and since Event Horizon 1.0.0 of `io.github.hronosin.miracle.horizon` (its stable channel), including what each is documented to do. Merge rules of layers (RGCT) and of Blessings are API: the same hooks give the same result.
- Files: `miracle.mod.toml` (3.2), `miracle.project.toml` (3.3), `bake.toml` and the mod jar's layout (6.5, 8.1), `miracle.lock` (8.7).
- The command line: command names and aliases, their options, and exit codes (Appendix A); the solemn and boring names (Appendix B).
- The system properties and environment variables of 4.2.
- These output markers, which scripts MAY rely on: `HERESY:`, `Baked:`, `Amen.`, `YOU DIED`, `BONFIRE LIT` (from `bonfire`/`backup`), `NO MIRACLE OCCURRED`, and `[ok]`/`[!!]` in `confess`.

What isn't:

- Anything marked `@io.github.hronosin.miracle.api.Internal` (public only for technical reasons: `HookDispatch`, which patched game classes call; `Shapes`, which mods' redirect lambdas are relinked to; `TransformRegistry`; `Mods.revealed`, `Mods.entangle`, `Mods.launch`, `Mods.standIn`; in the library, `Being.look` and `Glossolalia`, its Molang and JSON reader for Event Horizon), and anything not public.
- Anything marked `@Experimental`: what only a library's experimental channel has (8.2; Event Horizon's `Quasar`, 9.15). Event Horizon has its own version number; since its 1.0.0 the rest of it is API as above.
- The bytecode RGCT writes into game classes (and into mod classes that redirect calls), the order of lines in reports, and all other output wording (Yukari included).
- Which game versions are supported (section 11): new ones are added as they come; an old one is dropped only in a minor release that says so.

A mod states what it needs with `depends` (`"miracle>=1.0.0"`, `"miracle-toolchain>=1.0.0"`, `"event-horizon>=1.0.0"`, `"event-horizon@experimental>=1.1.0"`). A mod that uses something added in a minor release (`Mods.entangled`, `entangles`, `against`: 1.1.0) depends on that release: `"miracle>=1.1.0"`.

## 13. Known limits

- Animation controllers play animations; their particle and sound effects aren't played. A rite played from the server isn't seen by players who come into range after it started.
- Natural spawning happens during play; new chunks aren't populated with sculpted beings at generation.
- Screens of one's own are plain game code, and differ between versions; only captions are portable.
- Modrinth doesn't list MiracleLoader as a loader, so `ascend modrinth` can't publish until it does (5.1).
- Lensing translates GLSL syntax, not meaning: includes and uniforms that one version has and another doesn't are the shader's business. Locations it adds follow declaration order, so varyings must be declared in the same order in both stages (or numbered by hand). Server-side post effects need 26.3; before, one effect at a time, from the client. Uniforms from code are for post effects only: a pipeline's shaders get the game's own uniforms. Pipelines (0.5) are for sculpted beings and (0.6) a mod's own particles, not the game's. Bedrock's particle effects (0.7 to 0.9): a billboard that isn't square is drawn with the game's square quads (9.15: exact from the camera when it faces the camera; fixed in the world, as close as a whole number of squares gets, and close up a long one turned edge-on leans a little); an effect on an entity reaches players near it when played, not those who come near later (playing a looping one again shows it to them). A looping effect at a point plays for `lasting` seconds. The game doesn't sort particles, so a soft-edged texture drawn `TRANSLUCENT` can hide, at its faint edge, particles of the same layer drawn after it; additive ones can't.
- Quasar's lights (9.15) are for the eye: they go through walls, don't change the world's light, and a light that flickers, pulses or moves has the sections around it drawn again each time it changes, which a slow machine shows as sections a frame or two apart.
- Reach (8.10) reads names, not behavior: it's for telling players what a mod reaches for, not for catching a mod that hides it.
- `scribe sound` converts with ffmpeg or oggenc, which the toolchain doesn't bring: only ready Ogg Vorbis files need neither.
- Mappings are Mojang's only. Yarn and Intermediary ended with 1.21.11, the last obfuscated version, so none are planned.
- `miracle bake` does not fail on holes (6.5); read its report.
- The Prophecy sees only calls written in the dependent mod's own classes (9.3); `Blessing.priority` needs a constant.
- String references to game names outside RGCT targets (reflection) are never translated (6.3).
- Windows: checked under Wine with stand-in Javas and on one real Windows 11 (in a VM, so without OpenGL: the client stops at its window); `test.sh` is bash (WSL on Windows).
- MiracleLoader needs Java 25, so the oldest reachable versions are those that run on it. `Resurrection` (8.8) fixes the launcher's Java, not the game's: the game itself has to work on Java 25. The oldest version checked is 1.18.2, the floor (the loader, bake and `pray`; MiracleToolChain is 1.21.11 and 26.x only). Below it, to 1.16.5, nothing in the loader stops it, but it's unchecked and isn't worked on without a real need. Since 1.8.0 `pray` unpacks natives listed the old way (a library's `natives` map and `classifiers`, up to 1.18.2) into the version's `natives/` folder.
- Machina Temporis (8.11) stands in for Unsafe in LWJGL only (and asks Netty to do without): another library that denies itself on a new Java needs a backport of its own. Object offsets are made up, so an offset learned from the stand-in means nothing to real Unsafe or to native code. The Java agent (8.9) can't add JVM flags: started that way, the flags go into the launcher's JVM arguments by hand.

---

## Appendix A: exit codes

| code | when |
|---|---|
| 0 | success; also `messages`, `exorcise`, the rituals that don't say otherwise |
| 1 | a heresy; a failed download or disk operation; `confess` with sins; `heresy` with finds; `forge`; `zandatsu` on a non-mod; `bonfire rest` with nothing to rest at; `pray` when the game crashed but exited 0 |
| 2 | `miracle-bake` usage error |
| 130 | interrupted |
| other | `pray`: the game's own exit code |

## Appendix B: names

| solemn | boring | where |
|---|---|---|
| `genesis` | `new` | command |
| `bake` | `build` | command |
| `pray` | `run` | command |
| `confess` | `doctor` | command |
| `bonfire` / `grace` | `backup` | command |
| `messages` | `todo` | command |
| `zandatsu` | `inspect` | command |
| `exorcise` | `clean` | command |
| `consecrate` | `install` | command |
| `scriptorium` | `ide` | command |
| `ascend` | `publish` | command |
| `litany` | `mods` | command (8.47) |
| `hagiography` | `mod` | command (8.47) |
| `gospel` | `description` | `miracle.mod.toml` (3.2) |
| `apostles` | `contributors` | `miracle.mod.toml` (3.2) |
| `relics` | `links` | `miracle.mod.toml` (3.2) |
| `reflection` | `launcher_mirror` | `miracle.project.toml` (3.3) |
| `Omens` | `Events` | library |
| `Blessings` | `Tweaks` | library |
| `Sermons` | `ChatCommands` | library |
| `Commandments` | `Config` | library |
| `Scripture` | `Resources` | library |
| `Proclamations` | `Notices` | library |
| `Creation` | `Content` | library |
| `Telepathy` | `Networking` | library |
| `Gestures` | `Keybinds` | library |
| `Communion` | `Handshake` | library |
| `Rosary` | `StateMachines` | library (8.41) |
| `Beads` | `MachineBindings` | library (8.41) |
| `-Dmiracle.rosary=trace` | `-Dmiracle.statemachines=trace` | property (8.41) |

| `Sacristy` | `ModData` | library (8.42) |
| `Phylactery` | `Attachments` | library (8.42) |
| `Being` | entity type | library (9.11) |
| `Shrine` | block entity type | library (9.11) |
| `Sanctuary` | block with a block entity | library (9.11) |
| `Vigil` | ticking | library (9.11) |
| `Hallowed` | synced block entity | library (9.11) |
| `Reliquary` | container block entity | library (9.11) |
| `Vision` | menu type and screen | library (9.11) |
| `Altarpiece` | block entity renderer | library (9.11) |
| `sculpted` | custom entity model | library (9.11) |
| `scribe` | `assets` | command |
| the cantor (`scribe sound`) | sound import | command (5.2) |
| `entangles` | soft dependency | `miracle.mod.toml` (3.2, 8.2) |
| `dictionary` | `mappings` | command |
| the Inquisition | packet tripwire | library (9.12) |
| `Verdict.SPARE` / `SMITE` | `ALLOW` / `CANCEL` | library |
| heresy | user error | everywhere |
| the Prophecy | static usage analysis | library (9.3) |
