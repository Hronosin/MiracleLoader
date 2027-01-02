# Changelog

What each version of MiracleLoader did, newest first, and what was learned on the way. Plans are in [docs/NOTES.md](docs/NOTES.md); ideas not yet planned, with their priority, in [docs/IDEAS.md](docs/IDEAS.md). Each release's files and hashes are on [GitHub's release page](https://github.com/Hronosin/MiracleLoader/releases).

## 1.55.1

*The mods on Architectury: REI, Custom Villager Trades and Leawind's Third Person run as on Fabric.*

Architectury's season, part 3: the mods on it. Among the 600 most downloaded Fabric mods for 26.4 on Modrinth only three need Architectury: REI, Custom Villager Trades and Leawind's Third Person. With a probe reading each (REI's overlay and its 2008 entries, Third Person's camera and its move impulse while walking, CVT's command and config), all three print the same as on real Fabric.

- Third Person's `@ModifyArgs` at a `new Vec2(...)`: OPWGB 1.16.2 translates it as a wrap of the new; a test on the fake game (a `Hook` made of two floats, swapped and changed).
- REI reaches into Fabric API's inside `ModResourcePackCreator` (its local recipes' mod data packs): Embroidery 0.23.1 has it, over Scripture's packs (`Scripture.modPacks`); a self-test check.
- Custom Villager Trades' own bug on 26.4 (a config file named after a `ResourceKey`'s text) shows on real Fabric too; left to its author.

## 1.55.0

*Architectury runs whole: Miracle Embroidery brings all the Fabric API it asks for (level rendering, creative tabs with pages, menus with data, particles, entity events, loot tables, biome modifications, mod registries, attributes, resource loader v0), and a mod written on Architectury's API prints what it prints on real Fabric.*

Architectury whole. Hronosin's idea: two commits with an isekai title each that tells the whole plot, "The Long-Awaited Reunion of Paper and Miracle", after Dr. Stone's seasons. (In two parts, one release when both are in.)

- **Part 1** (Miracle Embroidery 0.23): Fabric API's `client/rendering/v1` level events (the whole `level` package), `ModelLayerRegistry`, `LivingEntityRenderLayerRegistrationCallback`, `ClientTooltipComponentCallback`; creative tabs (whole: contents events, Fabric's builder and output, the mods' tabs on pages with buttons and K/N); menus with data (whole: Fabric's open-screen payload, byte for byte); particle providers with sprite sets. On 26.3 and 26.4.x. Done by two agents in parallel, each with a probe mod that prints the same lines on real Fabric (0.170.0+26.4.1) and on Miracle: rendering with improved transparency off and on; tabs, pages, menus and particles.
- Found on the way: the loader relinked `WrapCallMany`/`WrapDoMany` lambdas like the fixed shapes, and their first use failed with a ClassCastException (`Shapes$NamedDo` is no `WrapDoMany`); fixed, with a test mod writing both as lambdas. `widen.txt` opens nested classes for javac too.
- Lacuna on Architectury after part 1: 33 classes left, all part 2's (biome, entity events, loot, registry builder, entity tracking, object builders, resources).
- Left open: Fabric's creative tabs make `Gameplay` warn about Embroidery's own hook; Fabric API 26.3's older `LevelRenderContext` isn't provided (26.3 gets 26.4.1's API).
- **Part 2** (Embroidery 0.23, OPWGB 1.16.1): entity events (damage, death, conversion, all of sleep, mob effects with the command behind them), loot tables whole, entity tracking, biome modifications, mod registries and entry-added callbacks, default attributes and entity data serializers, resource loader v0 on v1. Two agents again, each with a probe mod compared with real Fabric (112 and 34 lines, the same but for an order that is random on Fabric itself, `Set.copyOf` in `removeAllEffects`).
- Then Architectury itself, with a probe written on Architectury's API (registries, tab, entity, events, loot, biome, reload): it didn't start at first, OPWGB refused its `MixinLightningBolt` (a constructor that only throws, which Mixin ignores); fixed, and RGCT's false warning about `arch$holder` too (a default given by an interface below). After that the probe printed the same 46 lines as on real Fabric.
- Found on the way: v1's reload listeners' shared state had no registries nor features (reading them threw); it has them now.
- Left open: registry sync (no id remapping: a mod registry's ids agree when both sides run the same mods); data-driven biome modifiers; the rest of object-builder; `modifyPools` writes a final field by reflection (JEP 500).

## 1.54.0

*The installer becomes Sacerdos Miraculi (Miracle Hub): tabs, other versions from GitHub's releases (checked against their SHA256SUMS), updating every install at once, importing a friend's instance by dropping its zip.*

**Sacerdos Miraculi**, the installer grown into a hub (Hronosin's name; Latin: the priest of the miracle, who consecrates, confesses and casts out, as `consecrate`, `confess` and `exorcise` do; Miracle Hub for the boring name). The program is `miracle-hub`, `miracle-installer` its old name beside it.

- Three tabs: Install, Instances, About.
- Other versions: GitHub's releases from 1.52.1 on (the first with `SHA256SUMS`), each file checked against it, kept in the system's cache. `--releases`, `--release V`.
- Updates: every install older than the version chosen, at once, each keeping its libraries. Hronosin's own 26.3 still had 1.52.0, which is what the button is for. `--update`.
- Importing a friend's zip by dropping it on the window (or `--import`), repaired as it comes in: the other half of 1.53.1's "Pack for a friend".
- Folder buttons; a check for a newer release, only when asked. Nothing is sent anywhere otherwise.
- Discussed and left for later: short notes in the window asking to tell friends or to write mods (Hronosin: not yet, no pushing); a mod check ("will this Fabric jar run?") and "what broke?" on the logs; MiracleToolChain in a window of its own (a "Workshop" tab). Next: Architectury whole.

## 1.53.1

*An instance you can give to a friend: the installer packs one without your machine's Java and wrapper commands, and fixes one that came with them.*

An instance you can give to a friend. Hronosin sent theirs (MiracleLoader and a few Fabric mods) as it was, and it didn't start on the friend's Windows; installed with the installer and the mods added by hand, it did.

- Found in the Windows VM with Hronosin's own instance copied in: `The wrapper command "taskset" couldn't be found.` Their Linux Prism runs the game under `taskset -c 0-3`, kept in `instance.cfg`. The instance's Java path was dead too, but with `AutomaticJava` on Prism 12 found a Java 25 itself. MiracleLoader's own files (the component, the jar, OPWGB's translations, `miracle.lock`) held no path of this machine.
- The installer: `--check` / `--repair` (and a warning with a Fix button under the selected instance) for commands whose program this system hasn't, a dead Java path, a dead `-Dmiracle.java`; `--share` ("Pack for a friend...") zips an instance without them, nor logs, nor worlds unless `--saves`.
- Checked: the fixed copy and the zip, imported with Prism's own Import, both reached the title screen in the VM (26.3, Sodium, JEI, FerriteCore and the rest through OPWGB) with nothing changed by hand; the window's warning and Fix in Russian.
- Not done: `compatibleJavaMajors: [25]` in the loader's component, so Prism would pick a Java 25 for 1.21.11 by itself. Prism refuses to start an instance on a Java not in that list, and 1.21.11 instances start on their Java 21 before `Resurrection` moves them to 25.

## 1.53.0

*The title screen's lines in a column at the left, the corner for mods (`Marginalia`) and MiracleToolChain's jokes; releases built locally again.*

The title screen's bottom lines, as Hronosin drew them (a screenshot with the zones in colour), and releases built locally again.

- The left column, from the top: Mojang's copyright (moved from the bottom right, still the button for the credits), the game's version line, `MiracleLoader <version>`, a line for each thing alongside (`FabricMC via OPWGB`). The one long line ran into the copyright on a narrow window.
- Where there's room: tried in the VM at the default 854x480 window, the column over the buttons' row ran into "Options...". So the lines go where the menu leaves room (measured from the screen's widgets): the column as drawn; else the copyright stays at the bottom right; else the game's line at the bottom and ours over it, beside the buttons; else one line as before. The note takes the rows free on the right.
- The bottom right corner is `Marginalia` (`TitleCorner`), new loader API: one note at a time, by priority, asked for when a title screen opens, wrapped upward no wider than what's left. `-Dmiracle.marginalia=off` / `-Dmiracle.titleCorner=off`.
- MiracleToolChain 1.51.0 writes jokes there, a second splash text (Hronosin's three ideas, and more), Russian or English as the game speaks; `title_jokes = false` in its config turns them off.
- The fake game's title screen is now the real one's shape (a copyright button made in `init`, the version line drawn in `extractRenderState`), so `test.sh` checks where every line goes.
- Releases: built locally again (Hronosin: the sources are all there, nothing obfuscated, the hashes are what matters; Actions hours are better spent elsewhere). The workflow is gone; `tools/release/pack.sh` stays, with `SHA256SUMS`, the hash table, the installer's own SHA-256 and the commit in the exe.

## 1.52.1

*The installer works with TLauncher; releases are built by GitHub Actions, attested, with their SHA-256 listed and shown by the installer itself.*

What 1.52.0 did in the launchers Hronosin installed in the Windows VM (the official Minecraft Launcher from the Store, TLauncher), and releases you can check (Hronosin: who trusts binaries from a mod loader with no reputation, built where no one can see).

- TLauncher started the game with the empty jar the installer left beside its version (as Fabric's installer does; the official launcher replaces it, its sha1 being wrong), and found no game. Now there's no jar: both launchers download the game's jar there. One left by 1.52.0 is removed.
- The loader pinned `miracle.lock` for an "unknown" game before finding there was no game; now it checks the game's main class first and stops before anything.
- The installer printed Windows paths with both slashes.
- Checking: release files are built by GitHub Actions from the tagged commit (`.github/workflows/release.yml`, `tools/release/pack.sh`), attested (`gh attestation verify`), with `SHA256SUMS` and a SHA-256 table in the notes. The installer shows its own SHA-256 at the bottom of its window and with `--about` (read from its own file; a file can't hold its own hash), and both exes name their commit in their Windows properties. The README says how to check, and how to build it yourself.
- Seen on Windows: the official launcher keeps a profile added while it's open (it doesn't reread the file, but doesn't overwrite it on exit either, a changed version included); it wipes files it doesn't know from its own Java runtime; TLauncher ignores the profile's game folder and takes mods from `.minecraft/mods`; a Cyrillic nickname works. The VM has no OpenGL: Mesa's DLLs beside the game's `javaw.exe`.
- Left: on a narrow window "MiracleLoader 1.52.x (Modded)" on the title screen runs into Mojang's copyright line (to be talked over); builds aren't byte-for-byte reproducible yet.

## 1.52

*The `miracle` tool is a native program (Rust) that fetches its own Java 25, and `miracle-installer` puts MiracleLoader into Prism, MultiMC or the official launcher from a window, Java included.*

The `miracle` tool in Rust, and an installer with a window (Hronosin's ask: for players who don't know how to install Java 25 or what a cmd script is). Two agents, each in its own worktree, resumed once after a power cut; tested on a Windows 11 virtual machine (Russian) as well as here.

- A, the tool: `rust/core` and `rust/cli`, every command and alias with the same words, exit codes, files, environment and `-D` properties; Java 25 found as Resurrection finds it, or Temurin 25 fetched from Adoptium with its SHA-256 checked. Java stays where it must: `javac` and the baker for `bake`, the OPWGB reader for `exhume`, `lacuna`, `zandatsu`, and the game for `pray`. The wrappers prefer the native program; `miracle.jar` stays. MiniToml's port agrees with the Java one on 5064 generated documents; `pray`'s command lines are the same argument for argument on 26.4.1, 26.3, 1.21.11, client and server.
- B, the installer (`miracle-installer`, egui drawn by the CPU, so it opens without a GPU driver): Prism Launcher and MultiMC (the same files as `consecrate`, a new instance if wanted, a Temurin 25 JRE fetched into the launcher when the instance has no Java 25), and the official launcher's `.minecraft` as Fabric's installer does it (a version and a profile, which TLauncher and the like read too). Russian or English by the system. Refuses while Prism runs; uninstall puts `instance.cfg` back byte for byte.
- Found on Windows: the installer's headless mode printed nothing from `cmd` (a GUI program has no handles of its own; now a missing one is pointed at the parent's console, a given one kept); `confess` told Windows users to install Fedora's package.
- Version 1.52, not 2.0: nothing that's API changed (section 12 keeps 2.0 for removals).
- Checked: test.sh 2216 with the Java tool and 2216 with the native one; cargo test (core, cli, installer); the seven mods the same as on Fabric through both tools; on Windows 11: `miracle.exe` with no Java anywhere fetched Temurin, made a mod, baked it for 8 versions and ran a 26.4.1 server with it; the installer put MiracleLoader into Prism 12 (26.4.1 and 1.21.11, JRE fetched and checked), refused while Prism ran, and its window opened in Russian.
- Left: Prism won't start a game without a Microsoft account, so the game through Prism was checked on Linux by replaying Prism's launch; the official launcher's `javaVersion` for 1.21.11, TLauncher, a user with Cyrillic in the name, macOS and aarch64 builds; CurseForge and the Modrinth App.

## 1.51

*Namespaces: `namespace = "author::mod#tags"`, so two mods with a class of the same name both work, and a clash is said at the start.*

Namespaces (Hronosin's idea, from two authors both calling their client `LegacyClient`): `namespace = "author::mod#tags"` in miracle.mod.toml, and a mod's classes step aside when another mod has namesakes. Tried first on 1.50: two mods with one class name ran with the first jar's, in silence. No clash among ~50 real Fabric mods for 26.4.1, so no noise. 30 to 45 ms of a start in the smallest case with a clash. test.sh 2216, and as a Java agent 2216.

## 1.50

*Fixes, speed and limits: Telepathy survives players who leave and carries messages in pieces (1 MiB up, 64 MiB down), a throwing event handler is logged instead of crashing; Event Horizon 1.2 holds on bad inputs, doesn't load chunks for rays, and its world state ends with the world; the loader starts faster (game jars read past their signatures, OPWGB handlers through generated classes), says what's wrong in a mods folder, and reads more of TOML.*

Bugs, speed, limits, in the loader, MiracleToolChain and Event Horizon (toolchain 1.50, OPWGB 1.16, Event Horizon 1.2.0, experimental 1.3.0). Hronosin gave 1.50 wholly to fixes, after the agent making a mod with him hit `Singularity` (1.47.1) and then a server dying in `Telepathy.flushServer`. Three agents, stopped three times by power cuts at Hronosin's, each resumed from its commits.

- A, the loader: consecrate sees the Flatpak's Prism (`prismrun`; `MIRACLE_PRISM_PROCESSES`); a mods folder's broken jars, macOS `._` twins, names the encoding can't open, dangling links and `.JAR` said or skipped; translations keyed by the loader jar too and written atomically; RGCT reads a hook's helpers however deep (five deep lost its locals); `provides` duplicates warned, a mod needing its own provided id refused by name; MiniToml with a BOM, multi-line arrays, literal and multi-line strings, `\u`, sections and dotted keys, hex/octal/binary (OPWGB reads cards with it); `miracle.lock` atomic. Faster: game classes read past the jars' signatures (version detection 650-850 -> ~100 ms), Reach in parallel (505 -> 150-260 ms with seven mods), OPWGB's handlers called through a class made for each (9-15 -> 0.5-1.4 ns a call), each jar hashed and opened once; `-Dmiracle.timing=true`. A server to "Done" -5%, the client with the seven mods and Kotlin to the title -3% (a loaded machine: rough).
- B, MiracleToolChain: the reported crash reproduced (a mod sending to `getPlayer(uuid)` of one who left: null into a WeakHashMap, the tick's end died); now a send to null is said once, a player's outbox goes when they leave and at stop, one failing send never takes the tick. A client catching up after a hitch was judged a flood: the client paces its batches, the Inquisition judges an average. A throwing Omens handler is logged by mod and event (it crashed the tick, or turned a joining player away). The client kept the last world's level and menu. Messages bigger than a packet go in pieces (`miracle:piece`; 1 MiB up, 64 MiB down; old peers keep the old caps). Under load the library's share of the server tick -47%, its allocations -78%.
- C, Event Horizon: one bench mod over every public method with bad inputs and through a world's life, on dedicated servers and clients 26.4.1, 26.3, 1.21.11. Hangs (huge spheres, cones of 180 deg and more, outlines far from 0, `pity` of small chances), server crashes (a throwing task, boost, aura, Penrose formula, wormhole bridge: now only that part stops, logged), wrong answers (empty union, negative sizes, NaN curves and noise, `apex` after 400 ticks, Penrose's infinity x 0, pool rings); rays and standing checks no longer load chunks (a 3000-block ray loaded ~207); what belonged to a world ends with it. Penrose reads with a context ~60x faster; Nebula particles skip the game's collision where it's only air. `Ballistics.aim` searches 72000 ticks.
- Merged: SPEC met twice (8.51 A, 8.52 B, 8.53 C). Checked on the merge, built in a worktree of its own: test.sh 2187; check-140 the same but the sampler's Embroidery line ("resource conditions", Embroidery 0.22's since 1.49: golden updated, the old one kept); the seven mods the same as Fabric twice; the drop bench on 26.4.1 and 26.3 (clients killed while joining, raw clients dropping in login and configuration): the server alive and stopped cleanly, no NullPointerException. Mutations caught: A 10, B 8, C 4.
- Left: a throwing hook of any mod still goes into the game through RGCT's HookDispatch (as Mixin's would; a guard is a design question); Beads walks every entity each tick for ENTITIES machines (~1.7% of a tick); OPWGB's `transform()` of translated mods 1.7-2.6 s at start; HookDispatch's registration copies its array each time; relaunch in one instance and crash reports not looked at; lying Nebula particles still take the game's collision.

## 1.49

*LambDynamicLights and Ok Zoomer run on 26.4.1: Fabric's resource conditions and keys' contexts whole in Miracle Embroidery; `provides`, other ids a mod answers to; overlays in a mod's own `pack.mcmeta`.*

Embroidery 0.22, OPWGB 1.15.1, toolchain 1.49. "One more round of Embroidery": what LambDynamicLights and Ok Zoomer were waiting for.

- Fabric's resource conditions and `KeyMappingContext`, both modules whole (38 and 13 members).
- Found on the way: OPWGB, exhume and lacuna read Embroidery's 26.3 shapes on 26.4 (nobody had asked for a member that differs); `provides` in fabric.mod.json was dropped, so the Yumi libraries weren't found by the names they provide: now a key of `miracle.mod.toml` too; a mod's own `pack.mcmeta` overlays were ignored, the game's kind too; a fallback couldn't change an interface's abstract method.
- Checked on real games: a conditions probe on dedicated servers 26.3 and 26.4.1; LambDynamicLights (a torch in hand at night), Ok Zoomer and a keys probe on 26.4.1 clients. Neither compared with the real Fabric.
- test.sh 2140, and as a Java agent 2140.
- Next by what the scouted jars miss: Fzzy Config (configuration networking, creative tabs, registry builder), then Balm, REI and Puzzles Lib's loot events, menus, entity events.

## 1.48

*Controlify and Dynamic Crosshair start on 26.4.1: OPWGB 1.15 reads MixinExtras' expressions by its own grammar, mixins that extend a mod's other mixins, targets by pattern; operations (`a - b`, `-x`) as calls for RGCT; Fabric's login networking in Miracle Embroidery.*

OPWGB 1.15, Embroidery 0.21 (loader for `Rgct.operation`, `negation`, a load's `modifyResult`). Hronosin asked for another OPWGB round, and drew OPWGB an icon (his drawing as it is, the grey behind it made transparent).

- Expressions rewritten by MixinExtras' grammar, read from its source; mixins extending mixins; pattern selectors; FIELD without an opcode; nested jars by `fabric.mod.json`'s list; Mixin's service and environment as mods ask them. Embroidery: login networking, client tags, `FriendlyByteBufs`, the creative screen's pages (one).
- `miracle exhume` over ~47 mods for 26.4.1, lines not translating before and after: Dynamic Crosshair 39 to 0, LambDynamicLights 21 to 0, Controlify 15 to 0, Debugify 12 to 1, Fabric API 11 to 9, Sodium 1 to 0, Simple Voice Chat 1 to 0; none worse. LambDynamicLights then needs Fabric's resource conditions, so it doesn't run yet.
- On real 26.4.1 clients: Controlify and Dynamic Crosshair start and open screens; the login questions in singleplayer and on a dedicated server. No controller to try.
- The fixture `tests/fabric-sums` caught a pattern taking only the first method it matches. The self-test's reference has two more modules (creative tabs, tags), from Fabric API 0.170.1.
- test.sh 2131, and as a Java agent 2131.

## 1.47.3

Event Horizon 1.1.2 (experimental 1.2.2). Hronosin picked Lensing's particles on 26.4, a small thing, to try a release from the cloud with the lights going out at home. It was more than particles, and more than 26.4:

- 26.3 crashed ("OIT pipeline set for particle layer not specified") as soon as a Lensing particle was drawn with the video setting Improved Transparency on. Nobody had tried the setting.
- On 26.4 and 26.4.1 beings' pipelines had stopped working too, quietly: `RenderType.pipeline()` is gone, a pipeline is compiled for a subpass, and blend functions live in another package than pipelines. The log said "drawn the game's way" and the notes said "as before".
- Now each see-through pipeline has one per stage, and a mod's fragment shader gets the stages' ending by itself (`LensingStages`, `LensingGlsl`). 26.4 needs no fallback of its own any more: all by name, one class for 26.1 to 26.4.1.
- Checked: a bench mod (translucent, additive and solid particles, a `particles_add` nebula, beings like TRANSLUCENT, EYES and an additive CUTOUT, stained glass before and behind, a shader that clashes with the game's names only in the stages) on real clients: 26.3 and 26.4.1 with the setting off and on, 26.4 with it on, 26.2 and 1.21.11. The clash falls back with the reason logged; nothing crashes. Software OpenGL only: Vulkan not tried.

## 1.47.2

OPWGB 1.14.1. Fabric Loader's entry in Mod Menu had no icon ("?"); Hronosin asked for Fabric's, redrawn: not plain cloth but a manuscript, a scroll. OPWGB's jar carries its own 32x32 drawing at `assets/fabricloader/icon.png`: a parchment on the diagonal, as Fabric's cloth lies, rolled at both ends, lines of ink, a red wax seal (drawn by a script, ~/.cache/miracle-bench/icons/scroll.py). Seen in Mod Menu 22.0.0-rc.3 on a real 26.4.1 client. Built in a worktree of its own: another session was building in the main checkout. test.sh 2096.

## 1.47.1

Event Horizon 1.1.1. Hronosin, making a mod with another agent, found `Singularity.clear(...)` and `ray(...)` with a null entity throwing NullPointerException on a server: the game's `CollisionContext.of(entity)` does `Objects.requireNonNull` (javap, 26.x), and `ClipContext(…, Entity)` calls it. With no one to ignore, `CollisionContext.empty()` now; a block hit's position is made immutable (it was the clip's MutableBlockPos). Checked on real dedicated servers 26.4.1, 26.3 and 1.21.11 (~/.cache/miracle-bench/agent-ray: clear and ray through and over a wall, at and past a pig, before the fix every one threw); test.sh 2095.

## 1.47

*Mod cards: `description`, `contributors` with roles, `license`, `links`, icons by size, `banner`, `color` in `miracle.mod.toml`; launchers (Prism Launcher and its kin) show MiracleLoader mods' names, versions, icons, authors and descriptions through an `mcmod.info` mirror `bake` writes; `miracle litany` (`mods`) and `hagiography` (`mod`); Fabric mods (Mod Menu) see MiracleLoader mods' cards, and translations keep Fabric's.*

Mod cards, a break from OPWGB at Hronosin's asking (toolchain 1.47, OPWGB 1.14, Embroidery 0.20). Hronosin wanted mods named, versioned, authored and described as other loaders' are, with contributors and icons, and shown in the launcher's instance page; no Mods button of our own: MiracleToolChain and Event Horizon stay optional. Two agents.

- A, the card: `description` (`gospel`), `contributors` with roles (`apostles`), `license`, `links` (`relics`, http(s) only), `icon` as a size table, `banner`, `color`; MiniToml reads one-line inline tables. `Mods.Mod` carries them (`iconBytes(size)`, `bannerBytes()`; the old constructor kept). The start log names authors and the description's first line. Launchers don't read our toml: Prism's LocalModParseTask reads only other loaders' files, so `bake` (and this repository's build) writes an `mcmod.info` mirror, which Prism reads and nothing loads (`launcher_mirror = false`, alias `reflection`, opts out). Checked in Prism 12.0.0's own window under Xvfb (names, versions, icons, authors, descriptions) and with a port of its parser over every jar the build makes. `miracle litany` (`mods`) and `hagiography` (`mod`) read ours, Fabric's, Quilt's, (Neo)Forge's and mcmod.info cards.
- B, both ways through OPWGB: translations keep fabric.mod.json's description, contributors, license, contact links and icon sizes; Fabric mods see a MiracleLoader mod's card (type `miracle`, contributors as "Name (role)", contact from links, icons by size, Mod Menu's library badge and links); `getContainingMod` for jars let out of others. Mod Menu 22.0.0-rc.3 runs translated as it is; its entries for every mod both sides have are the same as on Fabric, field by field.
- Checked: test.sh 2092; the seven mods the same as Fabric; check-140 the same (lives 26.4.1 the same on a quiet run: another bench loaded the machine); Mod Menu's entries again on the merged build. Mutations caught: A 8, B 6.
- Left: Fabric Loader's own icon in Mod Menu (ours shows "?"; Fabric's is Apache-2.0); Prism marks mirrored mods "Forge" in its Loaders column, and draws Forge's anvil for one without an icon (the examples want icons); `consecrate` doesn't see a flatpak Prism running (its process is `prismrun`); nested mods' ModOrigin is PATH, Fabric's NESTED.

## 1.46

*Kotlin mods (language adapters as Fabric Loader has them, Fabric Language Kotlin as a library): Zoomify, Veinminer, Inventory Profiles Next; More Culling; OPWGB 1.13 with `owner.name(desc)` targets, injections into lambdas, a mixin's inner classes, config plugins reading real class nodes, invokers over public methods, `@ModifyVariable` shifted by; Embroidery 0.19 with permissions and data attachments whole.*

OPWGB again, and Kotlin (OPWGB 1.13, Embroidery 0.19, toolchain 1.46). Hronosin sighed at Kotlin; it turned out to be the least of it: Kotlin mods' mixins are Java, and the translator never tripped on Kotlin's own bytecode. Three agents.

- A, Kotlin: language adapters as Fabric Loader 0.20.1 has them (`languageAdapters`, an entrypoint's `adapter`, `LanguageAdapter.getDefault()`, Fabric's "Could not find adapter" before the first entrypoint), Fabric Language Kotlin as a library with its thirteen Kotlin libraries. Zoomify zooms as on Fabric (the held view pixel for pixel, `/zoomify` opens YACL). A mixin with two constructors takes its fields' first values from the first with line numbers, as Mixin does (Inventory Profiles Next). A `dup` on a jump's stack no longer stops exhume (Controlify). Second round, after B: entrypoint containers made when taken, as Fabric's (libIPN's `client` is a function: a proxy to Object crashed at start); Embroidery's convention tags for any mod depending on `fabric-api` (Veinminer's `#c:ores` was empty: it broke one block of six). IPN sorts a chest and Veinminer mines a vein of six, the same as on Fabric.
- B, Embroidery: `fabric-permission-api-v1` whole (57 members; Veinminer) and `fabric-data-attachment-api-v1` whole (35) over Phylactery, as content registries over the Sacraments; Fabric's `fabric:attachments` layout, so a world goes Fabric → ours → Fabric unchanged; saved data with a null DataFixTypes read as is (fabric-object-builder's). Client and server on 26.4.1 the same as Fabric's line for line; 26.3 too.
- C, the translator: More Culling runs with Sodium (faces counted the same as on Fabric, block by block). `@At` targets as `owner.name(desc)` (and with them `@ModifyArg` in a lambda), a mixin's anonymous class reaching its members through the graft, config plugins given the mixin's real class node (with Mixin's `Annotations` and Fabric's `VersionPredicate`), Indigo left alone when a mod asks for it, an `@Invoker` over the class's own public method (a StackOverflowError, as on Fabric), `@ModifyVariable` shifted `BY` (Architectury translates whole now).
- Merged: A merged rel-1.46 into its branch twice (after B, after C), so the last merge was clean; docs met in SPEC and COMPATIBILITY.
- Checked: test.sh 1915; self-test 332 on 26.3 and 26.4.1; check-140 the same but for the sampler's Embroidery line, which now says "convention tags" (the sampler depends on fabric-api; the golden updated, as Fabric has the pack there too); the seven mods the same as Fabric. Mutations caught: A 9, B 4, C 6.
- Left: attachments synced over Fabric's own wire (`fabric:attachment_sync_v1`; a mixed pair works, but the client doesn't see the values); Sodium's `? instanceof` expression; Voicechat's regex method target; More Culling goes around Fabric's renderer API (we have none), the same picture; Controlify (15 not yet); Fzzy Config (configuration networking, item groups, registry builder).

## 1.45

*A break from OPWGB, for modders: state machines (`Rosary`/`StateMachines`, with `Beads`/`MachineBindings`), a mod's own data in files (`Sacristy`/`ModData`) and attachments (`Phylactery`/`Attachments`); ties between sets settled (suggest, insist, yieldTo, merges, the dice, the player's pick) in RGCT, Blessings and Penrose (Event Horizon 1.1); Telepathy on 26.4 no longer judges a client's batch twice.*

A break from OPWGB, things that help modders (toolchain 1.45, Event Horizon 1.1). Hronosin's idea: states for abilities, but universal; storage past the scoreboard; his ties idea. Three agents.

- A, state machines: `Rosary` (`StateMachines`), game-free: one description, a machine per subject of any kind, the mod's own state and event types, guards, any-state moves, timers, `stay()`, states inside states (events bubble out, outer timers count through inner moves), enter/exit/tick/move hooks, run to completion, one thread per subject. `Beads` (`MachineBindings`), each optional: ticked per entity, block entity, level or every tick; kept in saved data (logout, restart, respawn, dimensions); synced to clients with late joiners; fired by a key and decided on the server; Molang queries for sculpted beings' controllers (late joiners see a lasting state, which `Rites.play` can't give). Fixed: Telepathy on 26.4 judged each client batch twice (`handleCustomPayload` hops threads itself since 26.4; the Inquisition called it a replay and would kick with `kick`).
- B, a mod's own data: `Sacristy` (`ModData`; Scriptorium was the CLI's already): typed readable books per world and per game, written only when changed, tmp + fsync + atomic move with a `.bak`, an unreadable file set aside and the backup read (said), names that can't leave the mod's folder, size limits; `Book.keep` saves a mod's object at each save. `Phylactery` (`Attachments`): data on entities, block entities, chunks and levels in one line: `saved()`, `synced()`/`syncedToOwner()` with late joiners, copied through portals and death by an explicit rule.
- C, ties between sets (`Ties`, in the loader): suggest, insist, yieldTo and dependencies, merges the value declares, the player's pick in `config/miracle/ties.toml`; the same in RGCT's layers, Blessings and Penrose; `/horizon ties`. Tested in all six load orders, 120 in Penrose's self-test.
- Then Hronosin, on Blessings' merges (the agent made them the kinder to the player): neutral instead, "total neutrality". Two merges added: `HURT`, damage as the game takes two blows inside the invulnerability frames (the bigger), and `DICE`, one value by the start's seed and the tie (where, and the values: not who said which, never the load order), `-Dmiracle.ties.seed` to play a start again. Blessings: `HURT` for fall damage and damage taken, `DICE` for jump power and speed. And his opt-in for mods that would rather not decide, as Mixin leaves its order to chance but out loud: `rgct.diceOnTies()`, a tie nothing else settles is rolled for when every mod in it asked (two insists still conflict, the player's pick still first). The first dice keyed on mod ids, so who said which changed the pick: the six-order test caught it, now keyed on the values.
- Merged: A and B met in MiracleToolChain's install, Prophecy's foresight and SelfTest; both kept.
- Checked: test.sh 1865; check-140 the same; the state bench (key, late joiner, controller, restart, death) and the storage bench (single player, dedicated server, remote client) on 26.3 and 26.4.1 as the agents had them; the ties bench on real servers, each kind settled the same on 26.4.1 and 26.3, the dice rolling a new seed each start; the seven mods the same as Fabric. Mutations caught: A 7, B 6, C 7, the dice 4.
- Left: a machine kept in world data (the seam is there: `Rosary.Keeper`, `Book.keep`); `sync`/`query` for levels; attachments through mob conversions; dice for `cancel(value)`; yields in `miracle.mod.toml`.

## 1.44

*OPWGB 1.12 and bug fixes: `CTOR_HEAD`'s `PRE_BODY`, `@WrapMethod` with `@Share`, invokers over the class's own, mixins into absent mods as Fabric says them, `exhume` over a mods folder; Embroidery 0.18 with Fabric's configuration handshake (a real Fabric peer, both ways); quiet where Mixin is quiet; ImmediatelyFast's map atlas checked; Reese's Sodium Options runs.*

OPWGB and bug fixes (OPWGB 1.12, Embroidery 0.18, toolchain 1.44). Hronosin's call: 1.44 OPWGB and bug fixes again, 1.45 a break (states and storage). Three agents; the API limit stopped all three midway, each went on from where it stood once it reset.

- A, the translator's leftovers: `CTOR_HEAD`'s `PRE_BODY` (Mixin's `findFirstBodyInsn`, by line numbers) and a fixture telling DEFAULT from POST_DELEGATE; `@WrapMethod` with `@Share` (the last declared outermost, the share per wrapper entry); an `@Invoker` named as the class's own private method takes its place as under Mixin (a StackOverflowError when called, as on Fabric); a mixin into an absent mod's class said as Fabric says it (a warning, `@Pseudo` silent, an error that stops the game for a required config of a mod built for Fabric Loader 0.19.4+); `miracle exhume` over several jars or a mods folder (Iris against Sodium: 0 not yet). Each checked line by line against real Fabric with a probe mod.
- B, a real Fabric peer: Fabric API agrees on channels while configuring (`minecraft:register` + ping 0xFAB71C, `c:version`, `c:register`); we said them only at join, so a Fabric server sent our client no recipes and JEI fell back. Embroidery's `Basting` speaks it; `minecraft:register` adds to what a side heard; the recipe sync asks first. Fabric/Fabric, Fabric server/ours, ours/Fabric client, ours/ours: the probe's lines the same, 2107 recipes synced, JEI on the server's.
- C, a bug hunt: the 30 popular mods fetched again for 26.4 (the old ones went with /tmp), no regressions; all 16 running mods at once on one client. Quiet where Mixin is quiet: an early load nobody patches is information; an abstract mixin's interface methods it never declares (`@LeftAbstract`, Iris's MixinBufferBuilder); an injection over several methods passes those without its point (Iris's submitCube*). ImmediatelyFast's map atlas against Fabric pixel for pixel (frame, hand, cartography table); either coordinate hook removed shows. Reese's Sodium Options runs, no code needed.
- Merged: only SPEC, test.sh and shelf's mixins json met; shelf now 24 mixins.
- Checked: test.sh 1466; self-test 306 on 26.3 and 26.4.1; check-140 the same (lives 26.3 once off by the pig walking away, the rerun the same); the four network pairings the same as Fabric's, no warnings Fabric's pair lacks; the seven mods the same as Fabric; the map atlas the same. Mutations caught: A 8, B 7, C 3 (+2 on the map bench).
- Left: a public method named as an invoker; `fabric:split` (over 1 MiB) and a Fabric peer on 26.3 untried; Kotlin (Zoomify, Veinminer), permission/v1 (Veinminer 2.14.1), More Culling (`@ModifyArg` in a lambda, an anonymous class reaching its mixin's methods), Architectury (73 classes of Fabric API).

## 1.43

*Iris (with shaders), Sodium Extra and ImmediatelyFast run with Sodium, JEI and Jade: RGCT adds enum constants and wraps of any number of values (`wrapMany`); OPWGB 1.11 with Mixin's `CTOR_HEAD`, `method = "*"` with constructors, other Fabric mods' classes in sight, Fabric Loader's own mods; Embroidery 0.17 with the screen API whole.*

Iris, Sodium Extra and ImmediatelyFast (OPWGB 1.11, Embroidery 0.17, toolchain 1.43). Hronosin's pick: the screen API to one agent, the mods to the others; Architectury waits with Create, a boss of the same size. Three agents: the screen API (A), Iris and Sodium Extra (B), ImmediatelyFast and Jade's name (C).

- A: `fabric-screen-api-v1` whole (63 members). Its drawing events had been at the head and end of the screen's own drawing, so the loading overlay fired them too; now around the `Gui`'s call only, as Fabric's `GuiMixin`, and a container screen's foreground once (after its contents, or its recipe book), the bench showed it twice. `Screens.getWidgets` is Fabric's `ButtonList`. The self-test now reads where the hooks land in the game's own classes.
- B: Iris 1.12.5 (196 mixins; a shader pack drawn offscreen) and Sodium Extra 0.9.10 (49 of 49). RGCT: enum constants (`enumConstant`; Mixin's enum mixins, class tweakers' `extend-enum`: Iris's `GpuFormat`s), wraps of any number of values (`wrapMany`, `wrapMethodMany`). OPWGB: `@ModifyReturnValue` with the method's arguments, `@At("INVOKE")` at a `super` call, `@At("FIELD")` with no opcode at a write, first values made with `this`, an accessor over the class's own method (as Mixin's `mergeMethod`), sesames before grafts, other Fabric mods' classes in sight of the translator (translated again when they change).
- C: ImmediatelyFast 1.18.0. Mixin's `CTOR_HEAD` (after `super`/`this`; `PRE_BODY` not yet, said so); `method = "*"` takes constructors, as Mixin's `TargetSelectors` does (IF's font atlas was resized in `add` but not in the constructor: text was garbage); Fabric Loader's own mods `minecraft`, `java`, `fabricloader` (Jade's "Minecraft").
- Merged: B and C both took wraps past nine, B with one array (`wrapMany`), C with typed shapes to sixteen; B's kept, no limit and one way, C's thirteen-value fixture runs through it.
- Checked: test.sh 1399; self-test 275 on 26.3 and 26.4.1; lives, Lithium, servers, sampler the same; the screen bench, Sodium+JEI+Jade+IF, Iris+Sodium+Sodium Extra, and all seven at once the same as on the real Fabric (dyes and all 101 lives lines). Each agent's mutations caught (A 3, B 10, C 6).
- Left: `CTOR_HEAD`'s `PRE_BODY`; an invoker named as the class's private method; a mixin into an absent mod's class (dropped with a warning; Fabric's behavior not checked); exhume doesn't see other mods; shader packs compared by eye only; IF's map atlas untried.

## 1.42

*Sodium, JEI and Jade run: Embroidery 0.16 (items, convention tags, messages, fluid rendering, screens' keys and mouse, recipe sync, packet contexts), OPWGB 1.10 with ASM in its jar, the game's own entries in its registries before the Fabric mods start (as under Fabric), and the brand: `miracle`, `fabric` to Fabric mods.*

Sodium, JEI and Jade run (Embroidery 0.16, OPWGB 1.10, toolchain 1.42). Three agents again, one group each: screens' keys and mouse, messages and recipe sync (A); fluid rendering, block tints and the submit records, for Sodium (C); items, convention tags and packet contexts, for Jade (B). Merged, then what only the whole could show:

- Embroidery 0.16: `fabric-item-api-v1`, `fabric-convention-tags-v2`, `fabric-message-api-v1` and `fabric-rendering-fluids-v1` whole; `client/screen/v1`'s keyboard and mouse events (and two bugs of `ScreenEvents` fixed), recipe sync on Fabric's own wire, packet contexts. Fabric's tag data names `minecraft:ice_caves`, which 26.3 hasn't: its 1827 entries of the game's are made optional, so a 26.3 world loads them. SPEC 8.31 to 8.33.
- Sodium needed three things of OPWGB: real ASM (it writes classes with ASM's `ClassWriter`, which Fabric's loader gives every mod; OPWGB carried only a stand-in `ClassNode`): ASM 9.10.1 now goes into `opwgb.jar` whole, fetched once at build from Maven Central and checked by SHA-256, its license beside it. An `@ModifyExpressionValue` at a field's store with `shift = BEFORE` (the value about to be stored: the instruction before the store). An interface mixin with no methods at all, still put on its target (Sodium casts `GameRenderer` to its empty accessor).
- JEI fell back to the client's own recipes ("This miracle server does not provide recipes to JEI") and ran the enchantment loading a second time: `RecipeSynchronization` was never called, because JEI syncs every serializer of the game's, and OPWGB started the Fabric mods before the game's registries had their contents. Fabric API makes the contents, binds each value as it's registered and the tags to empty, and only delays the freeze (its `BuiltInRegistriesMixin`, `MappedRegistryMixin`); OPWGB now does the same, on the client and on a server, 26.3 and 26.4.
- The brand: the game's server said `vanilla`, and JEI says so to the player. Hronosin's call: honest both ways, `miracle` to the game and Miracle mods, `fabric` to Fabric mods (an `everywhere` macro over the translated mods' packages), and the title screen says `· MiracleLoader 1.42.0 · FabricMC via OPWGB` (`Mods.alongside`).
- Checked: test.sh 1339 (the shelf mod: a bare interface mixin, a value changed before a store, a class written with ASM, the brands; the fake game got a brand and a title screen); self-test 253 on 26.3 and 26.4.1; the lives benches, Lithium, the server, the sampler the same; Sodium, JEI with Jade and the items bench, and the UI bench the same as on the real Fabric on 26.4.1, items and UI on 26.3 too. Mutations: each of the three OPWGB fixes and the Fabric brand taken out, each caught.
- Left: the screen API's drawing hooks; recipe sync with a real Fabric peer (its channels announced only in play); custom ingredients; `FabricOrderedSubmitNodeCollector`; Jade's mod name ("minecraft" where Fabric says "Minecraft", OPWGB's metadata of the game).

## 1.41

*OPWGB 1.9 compiles `@Overwrite` and `@Redirect` into the game's classes (RGCT's `replaceBody` and `wrapCompiled`): Lithium as fast as on Fabric.*

Speed (OPWGB 1.9). Lithium ran, but its world generation at half the real Fabric's pace: every `@Overwrite` and `@Redirect` went through OPWGB's dispatcher (boxed values, an `Object[]`, a context, a `MethodHandle` per call), and Lithium's are on the hottest paths (`SimpleBitStorage.get/set`'s validation: 157 million calls in one run of the bench, `Direction.getOpposite`, `LevelChunkSection.setBlockState`). RGCT's `replaceBody` and `wrapCompiled` put the graft's method in the game's code as a plain call, and OPWGB uses them for those two. Found with JFR (over a third of the world generation workers' samples in the dispatcher), then a count of calls per handler (a throwaway patch: JFR's stacks stopped at the method handles).

- Lithium: 84 overwrites and 63 redirects compiled in; chunks at the bench's moment 1167 and 1299 (the real Fabric with Lithium 1288, ours without Lithium 1274; 586 in 1.40, 715 with only the overwrites compiled in). The bench's line 1.40 missed (a chunk let go by `replaceWithPacketData`) is back: Lithium's lives the same as the golden.
- Left in the dispatcher: `@Inject` (its `CallbackInfo`), `@WrapOperation`, `@ModifyExpressionValue`, handlers with `@Local`s; Lithium's two hottest injects (12 million calls each, on `setBlockState`) don't keep it from Fabric's pace now.
- Checked: test.sh (`tests/body-mod`: a body on the object and a static one, a hook around a new body, a compiled wrap with the method's argument, a wrap that can't be compiled in because another layer is there, the conflicts and mistakes; javap of the dumped class shows the plain calls; with compiling in switched off, all of it fails); the fixtures' overwrites and redirects compiled in, a `new` left wrapped.

## 1.40

*Lithium runs: OPWGB 1.8 translates the last of its mixins (class constants, injections into grafted methods, unnamed locals, interface shadows), `miracle exhume` translating as it reads, so the two can't disagree; Embroidery 0.15 with Fabric API's lookup and transfer modules whole (hoppers, droppers and crafters into any mod's storage); `miracle lacuna` sees what Fabric API injects into the game.*

Lithium runs (OPWGB 1.8, Embroidery 0.15, toolchain 1.40). Three agents first, each on its own branch and build, merged here: the translator's three of Lithium (`@ModifyConstant` of an `instanceof`'s class, an `@Inject` into a method a mixin adds, `@ModifyVariable` at `NEW` with `@Local`; unnamed locals `#slot` from stack map frames, method limbs on interfaces), Fabric API's lookup and transfer modules (`api/lookup`, `api/transfer`, `isModLoaded` from the modules a jar holds), and `miracle lacuna` reading Fabric's injected interfaces (`--minecraft`/`--game`). Then Lithium on a real 26.4.1 client, crash by crash, each fixed with a fixture that fails without the fix (a mutation, checked each time):

- `<init>` as an INVOKE target: Mixin's matches both a `new`'s constructor call and `this(...)`/`super(...)`; RGCT's `Rgct.constructorCall` names the latter. `Install.check` puts every plan line to a scratch RGCT when translating, so what RGCT refuses is the translator's problem, not the game's.
- Game classes loaded during `transform()` (43 by the toolchain and Embroidery, through the verifier, `LambdaMetafactory` and frames the bake recomputed): each moved into a nested class loaded at call time. The loader now warns about early loads nobody patches (`tests/peek-mod`).
- A conflicting default (`getMinY`, two interfaces): a class mixin's methods are the class's own, as Mixin merges them (`@Own`, a bridge `invokespecial Graft.m`); an agent's harness found three more cases (lost, renamed, self-calls), all fixed.
- An interface mixin's private handler (`IllegalAccessError`): made public as a class mixin's. Its static `@Shadow`s (Lithium's `BlockGetterMixin.traverseBlocks`, `AssertionError` from the stub): they call the target's.
- An anonymous class in a handler (`EntitySectionStorageMixin$1`, `NoSuchMethodError`): it takes the graft's type.
- An interface mixin with no method that gives `Container` Lithium's inventory interfaces (`ClassCastException` in the hoppers): grafted.
- Speed, not yet: with Lithium the client had 586 chunks at the moment the bench shrinks the view, against 1288 on the real Fabric with Lithium and 1274 here without it, so one line of the bench (a chunk let go by `replaceWithPacketData`, which only happens while chunks still stream in) doesn't come. JFR: over a third of the world generation workers' samples are in OPWGB's dispatch (`Handler.call`, `Translated.wrap`, the overwrite hook), Lithium's `@Overwrite`s of tiny hot methods going through a `MethodHandle` each call. Compiling overwrites and injections in as direct calls of the graft is next.
- Flaky, not a regression: lives on 26.3 once gave `no drops yet false` (a race of the bench's, twice the same as the golden on rerun).
- Checked: test.sh 1216/0; self-test 149 on 26.3 and 26.4.1; lives 26.3 and 26.4.1, dedicated servers and the sampler the same as their goldens; Lithium's lives the same as the golden and as the real Fabric with Lithium but for that one line.

## 1.39.1

*Every churchly switch with its plain name, as every churchly command has: `MIRACLE_EVENT_LOG` for the witness, `MIRACLE_NO_PAUSES` for the impatient, `MIRACLE_REMARKS=0` for Yukari.*

The plain names the switches were owed. Every churchly name has a plain one (the rule since the first commands: `pray`/`run`, `lacuna`/`gap`), but three switches had only theirs: the witness (new in 1.39) now also answers to `MIRACLE_EVENT_LOG`/`-Dmiracle.eventLog`, `MIRACLE_IMPATIENT` to `MIRACLE_NO_PAUSES`, `MIRACLE_YUKARI=0` to `MIRACLE_REMARKS=0`/`-Dmiracle.remarks=false`. SPEC's table of switches now lists the witness and `lacuna`'s `MIRACLE_EMBROIDERY_JAR`, which 1.39 left out. Checked: each plain name does what its churchly one does (test.sh: Yukari silent by env and by property, `fast --seconds 5` without a pause, the witness narrowed by `MIRACLE_EVENT_LOG`, and `-Dmiracle.eventLog` before `MIRACLE_WITNESS=0`).

## 1.39

*`miracle lacuna` (what Fabric mods use that Embroidery hasn't got); Embroidery 0.14: every stand-in checked against Fabric API's jar, the witness (`MIRACLE_WITNESS`), and the bench's real client run on the real Fabric with the same output.*

The four ideas after 1.38, each made by its own agent, on its own branch and build, and merged here: `miracle lacuna`, conformance of every stand-in, the witness, and the bench on the real Fabric.

- `miracle lacuna` (alias `gap`), the bench's `fapigap.py` made a command. On the scouted mods it agrees with the prototype but where the prototype was wrong (checked with javap): `TriState.ordinal()` is the JDK's `Enum`'s, not a gap, and two classes used only as lambdas (`AttachmentSyncPredicate`, `EffectEventContext`, in Architectury) were missed by the prototype. Today: 8 mods, 118 classes of Fabric API missing, no member of a class Embroidery has.
- Conformance: every Embroidery class under `net/fabricmc/fabric/api/` against Fabric API 0.170.0's jar (195 classes, 697 members, 17 modules). Two methods Fabric doesn't have were removed (an extra `QuadView.buffer` overload, a public helper on `FabricBlockStateModelPart`); `MeshQuadCollection`'s quads for the game stay, listed, as Applique needs them. A test-made invented method and a changed descriptor each fail it.
- The witness (`MIRACLE_WITNESS`): off, the invoker is the factory's own object; on, 21 scenarios (every behavior by every exception handling, chains, `invokerUntil`, an `Error`) give the same calls, order, answers and exception objects. Tried on a dedicated server with a test mod.
- The real Fabric: Fabric Loader 0.20.1 with Fabric API 0.170.0 on 26.4.1, the bench's lives mod unchanged (`realfabric/run-lives-fabric.sh` on the bench). It differed from Embroidery in two lines, both the same cause: Fabric registers its own chunk listeners (block entities going with their chunk) in its module's initializer, among the mods', whose order it doesn't promise (it shuffles mods in development; in production probes `aaa-` and `zzz-` saw opposite answers). Embroidery registers them first, one of the allowed orders; the docs no longer promise "first", and the bench checks that the block entities are told, not when. After that the outputs are the same, line for line.
- Checked: self-test 119 on 26.3 and 26.4.1, with the witness off and on; test.sh (below); the real client on Embroidery the same on 26.3 and 26.4.1 and the same as on the real Fabric; a dedicated server and the 1.35 sampler unchanged.

## 1.38

*Embroidery 0.13: Fabric API's interaction events whole (blocks, items and entities used and hit, picks, fake players, the client's pre-attack, predicted breaks and hotbar scrolls), and `EventFactory`'s invokers by behavior; the client's block attack is now asked where Fabric asks it, after the game's own refusals, and told to the server.*

Embroidery 0.13, Fabric API's interaction events whole (`fabric-events-interaction-v0`, 58 members from its jar), and `EventFactory` whole (invokers by behavior and exception handling, 42 members with `Event`). What `fapigap.py` found missing for Architectury and others: using blocks, items and entities, attacking entities, `BlockEvents`, `ItemEvents`, picks, `FakePlayer`, `BlockAttackInteractionAware`, and on the client the pre-attack, predicted breaks and hotbar scrolls.

- Hooked where Fabric's mixins are (each point read with `mixdump.py` from Fabric's jar, the same in 26.3 and 26.4.1). A consuming client answer still tells the server through the game's prediction or packet, so the server's listeners hear the client's actions too, as with Fabric.
- Fixed on the way: the client's `AttackBlockCallback`, there since 1.23, was asked at the head of `startDestroyBlock`, before the game's own refusals (adventure, the world border); it never covered holding a block in creative (`continueDestroyBlock`) and never told the server. Now at the first `getAbilities`, with the prediction.
- `EventFactory`'s refusals are Fabric's words, read from its constant pool; a short circuit under `ADD_SUPPRESSED` still throws what was kept (read in `CombinedInvokerFactory.emitReturn`).
- The bench's own bug: the respawn at tick 100 went around the client's `PERFORM_RESPAWN`, which left the server waiting for the client to load, so every earlier run's server ignored the client's interaction and movement packets. The bench now respawns as a client asks; the far chest's line and a client chunk unload by `replaceWithPacketData` moved with it.
- Checked: self-test 92 on 26.3 and 26.4.1; the real client the same on both, and again on a rerun (a note block, a stick, snowballs, a pig attacked and leashed, picks, a fake player, the attack key, the mouse wheel; the server hears the client's side); a dedicated server unchanged. Mutations: 19 of the hooks, all caught by the client's run (the last after a block hit in adventure was added); 10 of the invokers, all caught by the self-test (the last after an early answer under `ADD_SUPPRESSED` was added).

## 1.37

*Embroidery 0.12: the rest of Fabric API's lifecycle events, which 1.36 said were whole and weren't: levels, chunks (their statuses too), block entities on both sides, the client's level changing.*

Embroidery 0.12, the lifecycle module whole, for real this time. 1.36 said it was; a new scan (`fapigap.py` on the bench: what the scouted mods call of Fabric API that Embroidery doesn't have) found five classes missing: `ServerLevelEvents`, `ServerChunkEvents`, `ServerBlockEntityEvents`, `ClientLevelEvents`, `ClientBlockEntityEvents`, which Architectury and Sodium use. The 1.36 self-test had compared members only of the classes it listed, so the missing ones never came up. Now its list is generated from Fabric's jar, the whole module (80 members, 90 with the player events).

- Hooked where Fabric's mixins are; Fabric's own listeners (loaded chunks, block entities going with their chunk, everything going with its level) registered first by the classes themselves.
- `FULL_CHUNK_STATUS_CHANGE` copies Fabric's per-holder tracking: one step at a time, never skipping.
- Found on the way: registering a field of Embroidery's helper during the transform phase made the verifier load `ClientLevel` early; the side is now asked of the level itself.
- Checked: test.sh 1004; self-test 73 on 26.3 and 26.4.1; the real client the same on both, and again on a rerun; a dedicated server and the 1.35 sampler unchanged. 12 mutations of the new hooks, 11 caught by the client's run. The one not caught drops the check that a promotion is said only from one step below: in the game, the check that the chunk is already whole stops the same cases first, so it stays as Fabric has it.

## 1.36.1

*Embroidery 0.11.1, a bug hunt against Fabric's mixins. Events now fire where Fabric's do: `SERVER_STARTED` after `initServer`; the server's ticks not while it's paused empty, and the client level's start before its entities tick; block breaks only past the game's own refusals, after a real removal, before the drops; block attacks only within reach; a connection's `JOIN` while the player can still be changed.*

The bug hunt after 1.36. Each Embroidery hook was checked against the point where Fabric's mixin fires. Seven were off, each shown on the released 0.11.0 by the real client or a dedicated server, then fixed:

- `SERVER_STARTED` came before the rest of `initServer`.
- The server's tick events fired while the server was paused empty, and `START` saw the old tick count.
- The client level's `START` came after its entities ticked.
- `PlayerBlockBreakEvents.BEFORE` fired for breaks the game refuses (a sword in creative).
- `AFTER` fired without a removal and after the drops.
- `AttackBlockCallback` was asked for blocks out of reach.
- Connection `JOIN` came after the abilities had gone out (a flight set at JOIN never reached the client), and `INIT` came late.
Left as it is: the server level's `START` precedes `handlingTick = true` by one store.

## 1.36

*Embroidery 0.11: Fabric API's lifecycle events, whole (reloads, syncs, saves, tags, players joining, leaving, respawning and dying, entities let in, equipment, the client's entities and chunks), tested by a real client that makes a world and leaves it.*

Embroidery 0.11: Fabric API's lifecycle events whole: `ServerLifecycleEvents` (reloads, syncs, saves), `ServerPlayerEvents` (`JOIN`, `LEAVE`, `AFTER_RESPAWN`, `ALLOW_DEATH`), `ServerEntityEvents` (`ALLOW_LOAD`, `EQUIPMENT_CHANGE`), `CommonLifecycleEvents`, `EntityLoadData`, `ClientEntityEvents`, `ClientChunkEvents`, each where Fabric's mixins fire it. A real client (offscreen) makes a world, lives in it and leaves, checked line by line on 26.3 and 26.4.1, with mutations. Next: Fabric's injected item and tag extras (`getCreatorNamespace`, `getCraftingRemainder`, `canBeEnchantedWith`, `TagKey.getName`, `DataComponentMap.Builder.contains`), with the game asking them where Fabric's mixins make it

## 1.35

*Block transformers as the game loads them (`Vicar.transformers`: a library's pass, told the source: the game, a mod, a datapack), the libraries' transforms added there as Fabric adds them; Embroidery 0.10 with `BlockTransformerEvents.MODIFY` and `ResourceSource`.*

Block transformers as the game loads them: `Vicar.transformers` (a library's pass over each, told whether it's the game's, a mod's or a datapack's), and the libraries' transforms added there, as Fabric adds them, so whoever reads the registry sees them; words after the load are tried last. Embroidery 0.10: `BlockTransformerEvents.MODIFY`, `ResourceSource`, `EventFactory.create(Class)`. Fabric's content registries and `BlockTransformerHelper`/`Events` are all there; `EventFactory`'s other new forms aren't

## 1.34

*The game's own block transforms from a library (`Vicar.transform`), after the game's, mods in id order; Embroidery 0.9 with every form of Fabric's `BlockTransformerHelper` (predicates, providers, whole transformers).*

The game's own block transforms from libraries (`Vicar.transform`), tried after the game's, mods in id order (a predicate can't be merged block by block). Embroidery 0.9: all of Fabric's `BlockTransformerHelper`, made as Fabric makes them (the self-test compares them through the game's codec); every member of Fabric's content registries is now there. `BlockTransformerEvents` came in 1.35

## 1.33

*Weathering in the Sacraments (`Sacraments.weather(SILVER, TARNISHED_SILVER)`): a block of copper's kind ages, lightning cleans it, an axe scrapes it, on 26.x and 1.21.11; Embroidery 0.8 with `registerNextStage` and `registerWeatheringCopperBlocks`.*

Weathering in the Sacraments (`weather(from, to)`): `WeatheringCopper#getNext`, `getPrevious` and `getFirst` answer ours once every block is registered (a block's states learn whether they tick at random as they're made, before a mod's words can be resolved, so they're told again as the registries freeze); an axe scrapes by a transformer of its own from 26.3. Two blocks ageing into one scrape back into the first by id. Embroidery 0.8: `registerNextStage`, `registerWeatheringCopperBlocks`. Predicates and providers came in 1.34

## 1.32

*Tags in the Sacraments (`Sacraments.fuel("#minecraft:wool", 77)`): a word on a tag is a word on what the data puts in it, `/reload` included, on 26.x and 1.21.11; Embroidery 0.7 with Fabric's `TagKey` forms.*

Tags in the Sacraments (`"#minecraft:logs"`), read from the game's bound tags at each question, so datapacks and `/reload` count; from 26.3 the words on tags reach item components as they're bound, before 26.3 the composter's table is rebuilt when the server applies its tags. Embroidery 0.7: Fabric's `TagKey` forms. Weathering came in 1.33

## 1.31

*Miracle Embroidery 0.6: Fabric API's content registries on `Sacraments`, every word signed with its mod's id (MiracleToolChain's `Vicar`); a mod's later word on a thing counts whichever name it used; OPWGB names a missing method's parameters.*

Embroidery 0.6, Fabric API's content registries on the Sacraments: `FlammableBlockRegistry`, `OxidizableBlocksRegistry.registerWaxable`, `BlockTransformerHelper` (blocks), `DefaultItemComponentEvents`, each word signed with its mod's id through MiracleToolChain's `Vicar`. Fabric API for 26.3+ has no fuel, compost, strippable, tillable or flattenable registries any more (the game's data took them), so those came as what replaced them. Tags came in 1.32

## 1.30

*MiracleToolChain's `Sacraments` (`Uses`): fuel, compost, fire, and tools on blocks (strip, till, flatten, wax), the same calls before 26.3's item components and block transformers and after. And a security pass over everything that comes from outside: a nested Fabric jar could write outside the cache by its id, a native library's entry by an absolute name; a client could fill the server's memory with mod lists or queue megabyte batches, and write into its log; a server's pack could crash clients with nesting or freeze them with particles; publishing tokens followed redirects. All fixed, with tests. [Why there's still no security manager](docs/GUIDE.md#security-or-there-is-no-security-manager).*

Content registries in MiracleToolChain (Hronosin's pick of what to borrow from Fabric API first): `Sacraments`, alias `Uses`, fuel, compost, fire odds, strip, till, flatten and wax, by id or supplier, merged by mod id. Embroidery's `FuelRegistry`, `CompostingChanceRegistry`, `FlammableBlockRegistry`, `StrippableBlockRegistry`, `TillableBlockRegistry`, `FlattenableBlockRegistry` and `OxidizableBlocksRegistry` (its waxing half) come next, standing on it; oxidation itself (a block weathering) waits. And a security pass over what comes from outside (nested jars, natives, client packets, server packs, publishing tokens), fixed with tests; the README says why there is still no security manager, and won't be one

## 1.29.1

*OPWGB 1.7: `fabric-api.jar` in `mods/` lends the modules Embroidery doesn't touch, translated like mods (those that can't be yet are left out with a word); a mixin into a game interface with default methods only; grafts read without loading anything (a mixin's game interfaces no longer load early).*

OPWGB 1.7 borrows from Fabric API: its modules none of whose API classes Embroidery has are translated like mods, each other's classes in sight, those that can't be left out (again, until none is). With 0.170.0 on 26.4.1, 4 of 30 come: convention tags, debug, serialization, sound; the rest wait for Embroidery's core (`EventFactory.create`, lifecycle and registry events, the configuration phase's networking, the resource loader's insides). RGCT: a graft onto an interface (default methods only: its superinterface), and grafts read by name, loading nothing (1.29.0's grafts extending a mixin's game interfaces loaded them early)

## 1.29

*OPWGB 1.6, the translator's fifth round: wildcard targets (`method = "*"`), `@Slice`, `shift = BY`, `@Inject` at a `NEW`, comparisons in expressions, `super` of an interface's default; RGCT: comparisons as calls (`Rgct.compare`), hooks at a `new`.*

OPWGB 1.6: `method = "*"` (every method with the point), `@Slice` (the points between its `from` and `to`, as encores), `shift = BY` on an `@Inject` (the point RGCT names that many instructions off), `@Inject` at a `NEW` (before the constructor's call, or after it), comparisons in expressions (`@ModifyExpressionValue`, `@WrapOperation`), `Iface.super.m()` (the graft extends the mixin's interfaces). RGCT: `Rgct.compare` (a conditional jump as a call), hooks at a call taking a `new`. Of the 12 mods not yet running on 26.4.1, 46 points the translator refused came down to 13

## 1.28

***Minecraft 26.4.1**, Fabric mods included: Embroidery 0.5 with a variant for 26.4 (its HUD, screens and commands), OPWGB 1.5.1 leaves 26.4's client registries open for the Fabric mods; the 16 mods of the compatibility list run on 26.4.1; created fluids swim like water on 26.4 and color the fog inside them; a fallback for 26.4 covers 26.4.1.*

Minecraft 26.4.1. Embroidery 0.5 is baked like the libraries, with a variant for 26.4 (`HudElement` updated with the delta and drawn without it, screen events without the mouse, commands from `registerVanillaCommands` and the client's `SuggestionBox`, one tint per quad); two dead hooks of every version fixed (disconnecting, the level renderer's reset). OPWGB 1.5.1: 26.4's client registries (entity renderers, particle providers, the debug screen's entries) frozen after the Fabric mods start. MTC: created fluids in `minecraft:swimmable` and their `ns:flowing_x` tag entries kept on 26.4, the fog inside a created fluid its own color, 26.4's fluid properties (drag, fall, fog, pathfinding). Bake: a fallback folder covers its patch releases; a fallback class naming a header the real one lacks is whole. The 16 mods of the compatibility list run on 26.4.1, client and server

## 1.27.1

*Created fluids look like themselves on 1.21.11 too, and a `Jet` is drawn upside down, hanging from the ceiling (26.x and 1.21.11).*

Created fluids' color and textures on 1.21.11; `Jet` drawn upside down (the game's fluid drawing mirrored: surface below, flow running up), on 26.x and 1.21.11

## 1.27

*MiracleToolChain's fluids (`Creation.fluid`, `miracle scribe fluid`), `Joshua` (the game's tick rate, merged) and the day's moments as omens; Event Horizon's experimental `Jet` (a fluid that falls up) and `Dilation` (time of its own in an area or for one entity).*

MiracleToolChain and Event Horizon by the layers rule. MTC: fluids (`Creation.fluid`: a source, its flowing half, the block and the bucket; color or textures, light, how it spreads; a mod's own `Spring.Flow` for one that behaves differently; `miracle scribe fluid` writes the tag that makes it swim like water), `Joshua`/`TickRate` (the whole game faster, slower or frozen for a while, merged by Penrose's rules), the moments of the day as omens (`dawn`, `noon`, `dusk`, `midnight`). EH's experimental channel: `Jet` (a fluid that falls up, on MTC's fluids) and `Dilation` (time of its own in a sphere or for one entity: mobs, block entities, crops)

## 1.26

*Embroidery 0.4: Fabric's renderer API (Applique), model loading, the resource loader's orderings and built-in packs; RGCT: loads of locals as calls, hooks at calls in a constructor after `super()` see `this`; OPWGB: `@ModifyVariable` at `LOAD`; **Continuity runs**, its connected textures drawn.*

Embroidery 0.4: the renderer API through its own renderer, Applique (a mod's emitted quads become the game's own, drawn by the game; meshes as parts' quads, through an opened copy of the game's `QuadCollection` at build time), model loading (plugins, block and item model modifiers), the resource loader's orderings and built-in packs (on MiracleToolChain's `Canon`: always on, or in the resource pack menu), block getters' biomes, blocks' appearance. RGCT: loads of locals as calls; hooks at calls in a constructor see `this` after `super()`. OPWGB: `@ModifyVariable` at `LOAD`. **Continuity runs**, glass joined into one pane; checked with a probe mod too (every block emissive, a gold square sewn onto each grass block), alongside the 15 mods of the compatibility list. Of the 30 scouted jars, 21 translate whole

## 1.25.1

[the compatibility list](docs/COMPATIBILITY.md) (15 Fabric mods checked running together); a mixin with several targets and fields of its own translates (Entity Culling)

## 1.25

*OPWGB's fourth round: MixinExtras' expressions, `INVOKE_ASSIGN`, `@ModifyVariable` at `STORE`, `@ModifyArgs`, `@ModifyReceiver`; RGCT: stores to locals and lambdas made as calls; Embroidery 0.3 with screens; Mod Menu runs on 26.3.*

The translator's fourth round: MixinExtras' expressions (the game's code read back into expressions when translating, each match a point RGCT names), `INVOKE_ASSIGN`, `@ModifyVariable` at `STORE`, `@ModifyArgs`, `@ModifyReceiver`; RGCT: stores to locals (`Rgct.store`) and lambdas made (`Rgct.lambda`) as calls. Embroidery 0.3: screen events and `Screens.getWidgets`, the client's lifecycle. Mod Menu runs on 26.3's client. Of the 30 scouted jars, 19 translate whole

## 1.24

*OPWGB's third round: `@WrapMethod` (RGCT's `wrapMethod`), `@At("NEW")` (wraps of a `new`), `@ModifyConstant` (`Rgct.constant`), super calls (super limbs); Embroidery 0.2 with client commands; GeckoLib, Entity Model Features and Not Enough Animations run on 26.3; a class loaded too early names who loaded it.*

The translator's third round: `@WrapMethod` (RGCT's `wrapMethod`, the body moved into a method of its own), `@At("NEW")` (wraps of a `new`), `@ModifyConstant` and `@At("CONSTANT")` (`Rgct.constant`), a mixin's `super` calls (super limbs), `this` in a constructor past `super(...)`. Embroidery 0.2: client commands, `PlayerLookup`, connection `INIT`s and per-connection receivers. GeckoLib, Entity Model Features and Not Enough Animations run on 26.3's client. Of the 30 scouted jars, 18 translate whole

## 1.23

***Miracle Embroidery** (Fabric API on RGCT): AppleSkin, Xaero's Minimap, Simple Voice Chat and YACL run on 26.3's client; Fabric's entrypoint timing and registry freeze; OPWGB checks what a mod calls of Fabric API and the game; RGCT: `implement` (an interface by name), `@Nomen` (a graft field's own name).*

**Miracle Embroidery 0.1**, Fabric API written again on RGCT, hooking only what the translated mods name: events and phases, lifecycle and ticks, commands, payload networking, keys, HUD elements, picture-in-picture, reload listeners, Fabric API's access wideners and injected interfaces. Fabric's entrypoint timing and registry freeze. OPWGB checks a mod's calls against Embroidery and against what Fabric API injects into the game. RGCT: `implement` (an interface by name) and `@Nomen` (a graft field's own name, Latin: nomen est omen). AppleSkin, Xaero's Minimap, Simple Voice Chat and YACL run together on 26.3's client. Of the 30 scouted jars, 13 translate whole

## 1.22

*OPWGB's second round: access wideners (and RGCT's `sesame`), `@Local`/`@Share`/`@ModifyVariable`/local capture, `@Inject` at a call (RGCT's `interceptAfterCall` for `shift = AFTER`), static and inherited members, jars inside jars, every entrypoint; Entity Texture Features and Cloth Config run on 26.3.*

The translator's second round: access wideners (RGCT's `sesame`, Ali Baba's word, opening classes and members as they load), `@Local`, `@Share`, `@ModifyVariable` and old-style capture resolved when translating, `@Inject` at a call (RGCT's `interceptAfterCall` for `shift = AFTER`), static `@Shadow`s, static accessors and constructor invokers, what a mixin `extends`, jars inside jars, every entrypoint key, more of Fabric Loader stood in for. Entity Texture Features and Cloth Config run on 26.3. Of the 30 scouted jars, 7 translate whole, and 7 more wait only for Fabric API

## 1.21.1

***Minecraft 26.4**: MiracleToolChain and Event Horizon run on it through fallbacks, 26.1–26.3 as before; mods' commands built from Brigadier's argument types keep working there.*

Minecraft 26.4, out on 8 December 2026: the library and Event Horizon run on it through fallbacks (registries, renderers, screens and particles in new places; commands that take only the game's own argument types)

## 1.21

***OPWGB**: Fabric mods in `mods/`, translated once into grafts and RGCT hooks, their config plugins and entrypoints run; FerriteCore runs on 26.3. RGCT: elements of array fields (`.element()`), `here.self()` and `here.arg(n)`, `graftAsIs`.*

The translator: Fabric jars in `mods/` translated once into grafts and a plan of RGCT hooks, config plugins and entrypoints run, Fabric Loader and Mixin stood in for. RGCT got elements of array fields (`args = "array=get"`), `here.self()`, `here.arg(n)` and `graftAsIs`. FerriteCore runs on 26.3, client and server, and saves what it's for (8 MB of a small server's heap). Of the 30 scouted jars, 2 translate whole (FerriteCore, Placeholder API)

## 1.20

*`miracle exhume`: OPWGB's reader, digging up Fabric mods to say what of them would come back (the first step of the translator).*

`miracle exhume` (alias `opwgb`): the translator's reader, telling for each Fabric mod what would come back and what's missing. On the 30 scouted jars: 92% of items translate; most wanted are static limbs (142), an intercept right after a call (`shift = AFTER`, 126), `@At("NEW")` (65), access wideners, `@ModifyVariable` (54), `@WrapMethod` (40) and config plugins (34)

## 1.19

*`encore` (one time of a call), `@AbOvo` (where a graft's field starts), `@Henshin` (a limb setting a final field): the last pieces before OPWGB's translator.*

`encore` (Mixin's `ordinal`, French, counted like a concert), `@AbOvo` (field initializers, Latin: from the egg), `@Henshin` (`@Mutable`, Japanese: transform!). Claude's names

## 1.18

*Fields: `Rgct.harvest` (reads) and `Rgct.sow` (writes), hooked like calls (the seventh step toward OPWGB).*

Fields, `Rgct.harvest` and `Rgct.sow` (`@At("FIELD")` with `@Redirect`, `@WrapOperation`, `@ModifyExpressionValue`, `@Inject`: about 70 uses). Claude's troll this time: Mixin's `opcode = Opcodes.PUTFIELD` against a farmer who harvests and sows, and a wrapper that doesn't sow is a scarecrow

## 1.17

*Locals set by hooks, and read and set by wraps and `modifyArg`/`modifyResult` (the sixth step toward OPWGB).*

Setting locals (`LocalRef`), and locals in wraps and `modifyArg`/`modifyResult` (`@WrapOperation`/`@ModifyArg` + `@Local`: about 110 uses)

## 1.16

*Locals: intercept hooks read the method's local variables, by name or by type and number (the fifth step toward OPWGB).*

Locals, `ctx.local(...)` (`@Local`, read only: about 490 uses)

## 1.15

*Limbs: a graft's reach into the class's own private fields and methods, checked when baked and when loaded, unlike Mixin's `@Shadow` (the fourth step toward OPWGB).*

Limbs, `@Limb` (`@Shadow`, `@Accessor`, `@Invoker`: about 1,300 uses). Hronosin's name: a limb stretched into private fields, and no limbo, unlike Shadow's Russian roulette

## 1.14

*`wrap`, `modifyArg`, `modifyResult`: calls wrapped by any number of mods at once, unlike `redirect` (the third step toward OPWGB).*

`wrap`, `modifyArg`, `modifyResult` (`@WrapOperation`, `@ModifyArg`, `@ModifyExpressionValue`, `@WrapWithCondition`: about 500 uses)

## 1.13

*Hooks at a call inside a method: before it, after it, or intercepting there, every time or the nth (the second step toward OPWGB).*

Hooks at a call (`@Inject(at = @At("INVOKE"))`)

## 1.12

*Grafts: a mod's interface on a game class, its getters and setters as fields (the first step toward OPWGB: Fabric and Forge mods on MiracleLoader, through RGCT).*

Grafts (interfaces and fields on game classes, needed by 28 of the 30 mods)

## 1.11

Before Multiplayer, the player is asked when mods change how the game plays (jump higher, run faster): on servers without them, that's cheating to an anti-cheat

## 1.10

Modded clients on vanilla servers (2b2t, Hypixel, Paper): mods that need the server play alone there instead of the client leaving

## 1.9

/ Event Horizon 1.0: Event Horizon's API frozen; libraries in two channels, stable and experimental; Quasar (lights) in Event Horizon Experimental 1.1

## 1.8

Machina Temporis: macros over whole packages (`everywhere`), `Unsafe`'s memory access written out with `java.lang.foreign` for LWJGL, the flags it needs added by `Resurrection`; `pray` unpacks natives the old way, and 1.18.2 is the loader's floor

## 1.7

Redirects of private and `super` calls (`Rgct.call`, `superCall`); animation controllers, Molang variables, a mod's own queries, and `Rites` to play an animation from code

## 1.6

Fallbacks with nested classes; hooks that change things as cheap as hooks that look; `interceptHead` on constructors; each mod's resources a pack of its own (tags and atlases merge); `communes_since`; `bonfire` that sees a running game

## Before 1.12

What the first versions built, before the log kept version numbers:

- Run the real 26.x client and server, Prism Launcher integration
- Hook access to arguments and return values, cancellation
- **Layers**: hooks declare effects that merge by fixed rules, so the result doesn't depend on mod order
- Priorities as a tie-breaker, clear conflict errors naming the mods
- Startup conflict check from the hooks' bytecode
- OSHI: `rawBytes` for bring-your-own bytecode tools
- OSHI: check against many versions' dictionaries at once, bake variants for obfuscated ones
- OSHI: fallback functions, and readable API jars to compile them against
- ~~Yarn dictionaries~~ Not needed: Fabric stopped Yarn and Intermediary after 1.21.11, the last obfuscated version, and Mojang's mappings cover every obfuscated version MiracleLoader can run
- Merge rules for well-known game values (MiracleToolChain's Blessings)
- `miracle.lock`: pin the startup analysis, so a mod update that changes behavior shows up as a diff
- Direct calls: patched spots bound to their hooks, so the JIT inlines them
- Transubstantiation: `redirect` replaces one call inside a method, at no cost per call
- Redirecting a `new` to a factory
- Mod dependencies in `miracle.mod.toml`, library mods, patching on behalf of dependents
- **MiracleToolChain** command line: genesis, bake, pray client/server, confess
- MiracleToolChain: `ascend` (publish to GitHub; to Modrinth once it lists the loader)
- MiracleToolChain: `scriptorium` (`ide`): IntelliJ IDEA, VS Code and Eclipse projects, with sources and fallback modules
- MiracleToolChain library: events, well-known values, commands, configs, data and assets
- MiracleToolChain library: registries (items, blocks), networking, keybinds
- MiracleToolChain library: entities (attributes, spawn eggs, vanilla or custom renderers)
- MiracleToolChain library: Communion, a join-time mod check with readable refusals
- MiracleToolChain library: block entities, inventories, menus and screens, portable captions
- MiracleToolChain library: block entity renderers, custom entity models from Blockbench, natural spawning
- MiracleToolChain library: Bedrock animations for sculpted models (with Molang)
- Resurrection: started by an older Java, the game relaunches itself in Java 25
- Java agent mode: `-javaagent:miracle-loader.jar` with the game's own main class, for any launcher
- Event Horizon Extension: vectors, curves, raycasts, ballistics, boosts and stats, auras, scheduler, particles, scale
- Event Horizon 0.2: QuantumFoam (random for the lazy), Penrose (merge rules for mods' own values), Telescope (`/horizon`)
- `entangles` (soft dependencies) and `against` (compile against other mods); `miracle scribe sound`
- Event Horizon 0.3: Wormhole (optional links between mods), Lensing (bring-your-own shaders, one dialect for every version), Chirp (sounds)
- Event Horizon 0.4: uniforms from code for post effects; a broken post effect switched off instead of crashing the game
- Reach: what each mod's code reaches for, at startup and in `zandatsu`; rendering only through the game's API (`-Dmiracle.rawGraphics`)
- The graphics backend, known before the game starts (`options.txt` or `-Dmiracle.backend`), and what it actually runs (`Lensing.backend()`)
- Apocrypha: whatever Java took away whole, back as a library mod in its old package; `apocrypha-bind` (JAXB's `DatatypeConverter`) shows how, and big ones (CORBA) are wrapped, not rewritten
- Event Horizon 0.5: Lensing's own pipelines, for mods' sculpted beings
- Event Horizon 0.6: particles of a mod's own, from code, drawn through its pipelines
- Event Horizon 0.7: particle effects from Bedrock's files (Snowstorm), emitters and curves included
- Event Horizon 0.8: Bedrock effects that follow an entity, and their events
- Event Horizon 0.9: billboards that aren't square, and facing modes along a direction
- Windows: `build.cmd`, `miracle.cmd`, and one Java build for every OS; `miracle consecrate` installs into Prism anywhere
- MiracleToolChain specification ([docs/SPEC.md](docs/SPEC.md))
