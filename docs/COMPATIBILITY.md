# Fabric mods on MiracleLoader

Which Fabric mods run on MiracleLoader, through OPWGB (the translator) and Miracle Embroidery (Fabric API, written again). Like WINE's AppDB or ProtonDB, but kept by hand: a mod goes into "Runs" only after it has actually run.

Checked with **MiracleLoader 1.26.0**, OPWGB 1.5.0, Miracle Embroidery 0.4.0, on **Minecraft 26.3**, 2026-12-13.

To use them, put into `mods/`, next to the Fabric mods: `opwgb-<version>.jar`, `miracle-embroidery-<version>.jar`, `miracle-toolchain-<version>.jar`. **Not Fabric API**: Embroidery stands in for it.

## Runs

Checked in the real game, all of them at once (16, since 1.26): the client starts, joins a single-player world and plays; the dedicated server starts and stops cleanly. "Runs" means that, plus what the notes say was seen working. It isn't a test of every feature of every mod.

| Mod | Version | Client | Server | Seen working |
|---|---|---|---|---|
| AppleSkin | 3.0.10 | yes | yes | |
| Cloth Config | 26.3.161 | yes | yes | |
| Continuity | 3.0.1 | yes | client mod | Connected textures: glass seen joined into one pane, with its default pack (`continuity:default`, which Continuity offers turned off) turned on in the resource pack menu |
| Entity Culling | 1.12.2 | yes | yes (nothing to do there) | |
| Entity Model Features | 3.3.15 | yes | client mod | |
| Entity Texture Features | 7.2.8 | yes | client mod | |
| FerriteCore | 9.0.0 | yes | yes | Less memory: 106.7 MB of heap on a server against 114.9 MB without it |
| GeckoLib | 5.5.7 | yes | yes | |
| Mod Menu | 21.0.2 | yes | client mod (left out, as under Fabric) | Its button in the game menu; its screen lists the mods |
| Not Enough Animations | 1.12.7 | yes | client mod | |
| Placeholder API | 3.2.0 | yes | yes | |
| Simple Voice Chat | 2.6.27 | yes | yes | Its voice server starts; `/voicechat` answers |
| Skin Layers 3D | 1.11.4 | yes | client mod | |
| Xaero's Minimap | 26.6.2 | yes | client mod | The minimap draws |
| Xaero's World Map | 1.47.2 | yes | client mod | |
| YACL (Yet Another Config Lib) | 3.9.7 | yes | client mod | |

### On Minecraft 26.4.1

Checked 2026-12-21 with MiracleLoader 1.28.0 (OPWGB 1.5.1, Miracle Embroidery 0.5.0 with its variant for 26.4), the same way: all 16 at once, each in its build for 26.4 (Continuity's 26.3 build says it runs on 26.4 too). The client starts, makes a world and plays through a scripted scene; the dedicated server (with the seven that have a server side) starts and stops cleanly.

| Mod | Version | Client | Server | Seen working |
|---|---|---|---|---|
| AppleSkin | 3.0.10 | yes | yes | |
| Cloth Config | 26.4.173 | yes | yes | |
| Continuity | 3.0.1 | yes | client mod | |
| Entity Culling | 1.12.3 | yes | yes | |
| Entity Model Features | 3.3.16 | yes | client mod | |
| Entity Texture Features | 7.2.10 | yes | client mod | |
| FerriteCore | 9.0.0 | yes | yes | |
| GeckoLib | 5.6 | yes | yes | |
| Mod Menu | 22.0.0-rc.3 | yes | client mod | Since 1.47 it lists MiracleLoader's own mods with what their `miracle.mod.toml` says (below) |
| Not Enough Animations | 1.12.8 | yes | client mod | |
| Placeholder API | 3.3.0 | yes | yes | |
| Simple Voice Chat | 2.6.28 | yes | yes | Its voice server starts; `/voicechat` answers |
| Skin Layers 3D | 1.12.0 | yes | client mod | |
| Xaero's Minimap | 26.6.4 | yes | client mod | The minimap draws |
| Xaero's World Map | 1.47.5 | yes | client mod | |
| YACL (Yet Another Config Lib) | 3.9.12 | yes | client mod | |

26.4 builds the client's own registries (entity renderers, particle providers, the debug screen's entries...) before the client starts; OPWGB leaves their freeze for after the Fabric mods start, as it does the game's other registries, and as Fabric API does.

### On Minecraft 26.4.1, since 1.40

Each checked on its own on a 26.4.1 client with the bench's mods (a world made, lived in, saved and left), every line of their output the same as on the real Fabric Loader 0.20.1 with Fabric API 0.170.0:

| Mod | Version | Since | Seen working |
|---|---|---|---|
| Lithium | 0.27.1 | 1.40 (at Fabric's pace since 1.41) | Hoppers moving items through its own transfer code; world generation as fast as on Fabric |
| Sodium | 0.9.4 | 1.42 | Its renderer draws the world, fluids through Fabric API's fluid handlers |
| JEI | 32.5.0.18 | 1.42 | The server's recipes synced to it (1288 crafting recipes), its overlay, keys and clicks |
| Jade | 26.4.3 | 1.42 | Its HUD over the block looked at |
| ImmediatelyFast | 1.18.0 | 1.43 | Text through its resized font atlas; with Sodium, JEI and Jade, the same as on Fabric; maps through its map atlas (in a frame, in hand, in a cartography table) the same as on Fabric, pixel for pixel (1.44) |
| Sodium Extra | 0.9.10 | 1.43 | With Sodium: all 49 of its mixins, Sodium's classes' too |
| Iris | 1.12.5 | 1.43 | With Sodium and Sodium Extra, shaders off: the world drawn through its pipeline and Sodium's, its formats added to the game's |
| Reese's Sodium Options | 2.2.9 | 1.44 | With Sodium: Sodium's video settings open as its menu, drawn as on Fabric |
| Fabric Language Kotlin | 1.14.4+kotlin.2.5.0 | 1.46 | A library: its language adapter makes Kotlin mods' entrypoints (`"adapter": "kotlin"`), its Kotlin libraries (stdlib, reflect, coroutines, serialization, datetime, io, atomicfu) let out as Fabric lets them out |
| Zoomify | 2.17.2 | 1.46 | With YACL and Fabric Language Kotlin: its zoom key held, the camera's field of view from 70 down to 17.5 (4x) and back, its state the same as on Fabric; the held view the same pixel for pixel; `/zoomify` opens its YACL settings screen |
| Veinminer (and its client part) | 2.14.1 | 1.46 | With Fabric Language Kotlin: its key held, one iron ore mined breaks the vein of six (an ore apart stays), six raw iron dropped, the pickaxe worn six, as on Fabric; its default group's `#c:ores` is Fabric API's convention tag, there since 1.46 for a mod depending on `fabric-api` |
| Inventory Profiles Next (and libIPN) | 2.3.9 (6.10.0) | 1.46 | With Fabric Language Kotlin: its sort buttons on a chest's screen, and its sort (the cursor over the chest) merging and ordering ten stacks into the same eight, slot for slot, as on Fabric; the screens the same pixel for pixel |
| More Culling | 1.10.0-beta.1 | 1.46 | With Sodium and Cloth Config: leaves culled through Sodium (its `CHECK` mode), the faces the game draws counted the same as on Fabric, block by block, and the screenshots the same but for particles and clouds; its config written the same. It takes its own path, not Fabric API's renderer's: Indigo isn't here (Embroidery's Applique is the renderer), so it's told `fabric-renderer-api-v1` isn't loaded |
| Mod Menu | 22.0.0-rc.3 | 1.47 | With Sodium, Zoomify, YACL and Fabric Language Kotlin: its screen opened and mods selected; every entry it makes (name, version, authors, credits, description, website, issues, source, license, links, badges, parent) the same as on Fabric for the mods both have, Fabric Language Kotlin's libraries under it; the details pane the same on screen. MiracleLoader's own mods listed too, from their `miracle.mod.toml` (description, contributors with roles, links, license, icon; a library badged). Fabric Loader's entry has no icon here |
| Architectury | 23.3.6 | 1.55 | A mod written on its API (registries, its own registry, a creative tab, an entity with attributes, lifecycle, player and entity events, a loot table, a biome, a reload listener): every line the same as on Fabric |
| Roughly Enough Items (with Cloth Config) | 26.4.827 | 1.55.1 | With Architectury: its overlay on the inventory, its 2008 entries, its plugins reloaded; its local recipes gather the mods' data packs |
| Leawind's Third Person | 2.6.0 | 1.55.1 | With Architectury: the camera behind the player, and walking forward with its move impulse |
| Custom Villager Trades | 26.26.3 | 1.55.1 | With Architectury: its config written; its own error on 26.4 (a file named after a `ResourceKey`) the same as on Fabric |

Started and looked at, but not compared with Fabric:

| Mod | Version | Since | Seen working |
|---|---|---|---|
| Controlify | 4.1.0 | 1.48 | With YACL and Mod Menu: its SDL library loads with its list of 499 controllers, a world and the game's menus open with its hooks in them. No controller was at hand: playing with one isn't checked |
| Dynamic Crosshair | 9.16 | 1.48 | With YACL: a world and the game's menus open. How its crosshair changes isn't checked |
| LambDynamicLights | 4.14.1 | 1.49 | A torch in hand lights the ground around at night, and no torch doesn't |
| Ok Zoomer | 20.0.0-beta.1 | 1.49 | With Mod Menu: its key held zooms in, let go zooms back; its HUD and crosshair options as its config says |

## Translates, but doesn't run yet

OPWGB translates the whole mod, but something else stops it.

| Mod | Version | What's missing |
|---|---|---|
| Fzzy Config | 0.7.7 | Fabric API's configuration networking, `FabricCreativeModeTab`, `FabricRegistryBuilder`: Embroidery's to bring |

## Not yet

What OPWGB says the mod needs, the biggest things first. `miracle exhume <jar>` says it for any mod.

None of the mods checked, since 1.55.1 (Architectury was the last).

Fabric API itself can go into `mods/` too (since 1.29.1): Embroidery stays the Fabric API mods get, and the modules it doesn't touch at all come from Fabric API's jar, translated like mods. With 0.170.0 on 26.4.1 that's convention tags, debug, serialization and sound; the others say what they wait for and are left out. The 16 above ran with it on 26.4.1, client and server.

## Adding a mod here

1. `miracle exhume <jar>`: what of it would translate, and what's missing.
2. If it translates: put it into `mods/` with OPWGB and Embroidery, start the game, join a world (and a server, if it has a server side), and look at what it's for.
3. Write down what was seen. A mod that crashes, or quietly does nothing, stays out of "Runs".
