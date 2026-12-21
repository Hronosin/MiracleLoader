# Ideas and proposals

Hronosin's ideas for MiracleLoader, including the wilder ones, written down here instead of being taken on the spot. Work goes by priority: the most important first. An idea moves to the roadmap in the README once it's being built.

## In progress

### OPWGB: Old Problems Will Go Back

Run Fabric and Forge mods on MiracleLoader by carrying their mappings and turning their mixins into RGCT, extending RGCT instead of hosting Mixin. Create is the boss at the end.

Scouting covered the 30 most popular Fabric mods for 26.3 and both builds of Create. RGCT covered 35% of their injections as it was, and 86% with small additions. Done, in order of how often mods need it:

- [x] 1.12: grafts (interfaces and fields on game classes, needed by 28 of the 30 mods)
- [x] 1.13: hooks at a call (`@Inject(at = @At("INVOKE"))`)
- [x] 1.14: `wrap`, `modifyArg`, `modifyResult` (`@WrapOperation`, `@ModifyArg`, `@ModifyExpressionValue`, `@WrapWithCondition`: about 500 uses)
- [x] 1.15: limbs, `@Limb` (`@Shadow`, `@Accessor`, `@Invoker`: about 1,300 uses). Hronosin's name: a limb stretched into private fields, and no limbo, unlike Shadow's Russian roulette
- [x] 1.16: locals, `ctx.local(...)` (`@Local`, read only: about 490 uses)
- [x] 1.17: setting locals (`LocalRef`), and locals in wraps and `modifyArg`/`modifyResult` (`@WrapOperation`/`@ModifyArg` + `@Local`: about 110 uses)
- [x] 1.18: fields, `Rgct.harvest` and `Rgct.sow` (`@At("FIELD")` with `@Redirect`, `@WrapOperation`, `@ModifyExpressionValue`, `@Inject`: about 70 uses). Claude's troll this time: Mixin's `opcode = Opcodes.PUTFIELD` against a farmer who harvests and sows, and a wrapper that doesn't sow is a scarecrow
- [x] 1.19: `encore` (Mixin's `ordinal`, French, counted like a concert), `@AbOvo` (field initializers, Latin: from the egg), `@Henshin` (`@Mutable`, Japanese: transform!). Claude's names
- [x] 1.20: `miracle exhume` (alias `opwgb`): the translator's reader, telling for each Fabric mod what would come back and what's missing. On the 30 scouted jars: 92% of items translate; most wanted are static limbs (142), an intercept right after a call (`shift = AFTER`, 126), `@At("NEW")` (65), access wideners, `@ModifyVariable` (54), `@WrapMethod` (40) and config plugins (34)

- [x] 1.21: the translator: Fabric jars in `mods/` translated once into grafts and a plan of RGCT hooks, config plugins and entrypoints run, Fabric Loader and Mixin stood in for. RGCT got elements of array fields (`args = "array=get"`), `here.self()`, `here.arg(n)` and `graftAsIs`. FerriteCore runs on 26.3, client and server, and saves what it's for (8 MB of a small server's heap). Of the 30 scouted jars, 2 translate whole (FerriteCore, Placeholder API)
- [x] 1.21.1: Minecraft 26.4, out on 8 December 2026: the library and Event Horizon run on it through fallbacks (registries, renderers, screens and particles in new places; commands that take only the game's own argument types)
- [x] 1.22: the translator's second round: access wideners (RGCT's `sesame`, Ali Baba's word, opening classes and members as they load), `@Local`, `@Share`, `@ModifyVariable` and old-style capture resolved when translating, `@Inject` at a call (RGCT's `interceptAfterCall` for `shift = AFTER`), static `@Shadow`s, static accessors and constructor invokers, what a mixin `extends`, jars inside jars, every entrypoint key, more of Fabric Loader stood in for. Entity Texture Features and Cloth Config run on 26.3. Of the 30 scouted jars, 7 translate whole, and 7 more wait only for Fabric API

- [x] 1.23: **Miracle Embroidery 0.1**, Fabric API written again on RGCT, hooking only what the translated mods name: events and phases, lifecycle and ticks, commands, payload networking, keys, HUD elements, picture-in-picture, reload listeners, Fabric API's access wideners and injected interfaces. Fabric's entrypoint timing and registry freeze. OPWGB checks a mod's calls against Embroidery and against what Fabric API injects into the game. RGCT: `implement` (an interface by name) and `@Nomen` (a graft field's own name, Latin: nomen est omen). AppleSkin, Xaero's Minimap, Simple Voice Chat and YACL run together on 26.3's client. Of the 30 scouted jars, 13 translate whole

- [x] 1.24: the translator's third round: `@WrapMethod` (RGCT's `wrapMethod`, the body moved into a method of its own), `@At("NEW")` (wraps of a `new`), `@ModifyConstant` and `@At("CONSTANT")` (`Rgct.constant`), a mixin's `super` calls (super limbs), `this` in a constructor past `super(...)`. Embroidery 0.2: client commands, `PlayerLookup`, connection `INIT`s and per-connection receivers. GeckoLib, Entity Model Features and Not Enough Animations run on 26.3's client. Of the 30 scouted jars, 18 translate whole

- [x] 1.25: the translator's fourth round: MixinExtras' expressions (the game's code read back into expressions when translating, each match a point RGCT names), `INVOKE_ASSIGN`, `@ModifyVariable` at `STORE`, `@ModifyArgs`, `@ModifyReceiver`; RGCT: stores to locals (`Rgct.store`) and lambdas made (`Rgct.lambda`) as calls. Embroidery 0.3: screen events and `Screens.getWidgets`, the client's lifecycle. Mod Menu runs on 26.3's client. Of the 30 scouted jars, 19 translate whole

- [x] 1.26: Embroidery 0.4: the renderer API through its own renderer, Applique (a mod's emitted quads become the game's own, drawn by the game; meshes as parts' quads, through an opened copy of the game's `QuadCollection` at build time), model loading (plugins, block and item model modifiers), the resource loader's orderings and built-in packs (on MiracleToolChain's `Canon`: always on, or in the resource pack menu), block getters' biomes, blocks' appearance. RGCT: loads of locals as calls; hooks at calls in a constructor see `this` after `super()`. OPWGB: `@ModifyVariable` at `LOAD`. **Continuity runs**, glass joined into one pane; checked with a probe mod too (every block emissive, a gold square sewn onto each grass block), alongside the 15 mods of the compatibility list. Of the 30 scouted jars, 21 translate whole

- [x] 1.27: MiracleToolChain and Event Horizon by the layers rule. MTC: fluids (`Creation.fluid`: a source, its flowing half, the block and the bucket; color or textures, light, how it spreads; a mod's own `Spring.Flow` for one that behaves differently; `miracle scribe fluid` writes the tag that makes it swim like water), `Joshua`/`TickRate` (the whole game faster, slower or frozen for a while, merged by Penrose's rules), the moments of the day as omens (`dawn`, `noon`, `dusk`, `midnight`). EH's experimental channel: `Jet` (a fluid that falls up, on MTC's fluids) and `Dilation` (time of its own in a sphere or for one entity: mobs, block entities, crops)
- [x] 1.27.1: created fluids' color and textures on 1.21.11; `Jet` drawn upside down (the game's fluid drawing mirrored: surface below, flow running up), on 26.x and 1.21.11
- [x] 1.28: Minecraft 26.4.1. Embroidery 0.5 is baked like the libraries, with a variant for 26.4 (`HudElement` updated with the delta and drawn without it, screen events without the mouse, commands from `registerVanillaCommands` and the client's `SuggestionBox`, one tint per quad); two dead hooks of every version fixed (disconnecting, the level renderer's reset). OPWGB 1.5.1: 26.4's client registries (entity renderers, particle providers, the debug screen's entries) frozen after the Fabric mods start. MTC: created fluids in `minecraft:swimmable` and their `ns:flowing_x` tag entries kept on 26.4, the fog inside a created fluid its own color, 26.4's fluid properties (drag, fall, fog, pathfinding). Bake: a fallback folder covers its patch releases; a fallback class naming a header the real one lacks is whole. The 16 mods of the compatibility list run on 26.4.1, client and server

Next, by priority:

1. Embroidery's next round, by what OPWGB says the scouted jars miss: more events (client entities and chunks, chat messages, tags loaded, recipes synced: Jade, JEI, Architectury), item and block extras injected into the game (`getCreatorNamespace`, `canBeEnchantedWith`, `getCraftingRemainder`), the lookup and transfer APIs (Lithium), data attachments, biome modifications; the rest of the renderer (moving blocks' emitted quads, the submit API, fluid rendering: Sodium). Each comes when a mod needs it, a module whole once one does.
2. What the scouted jars still need of the translator: wildcard method targets (5), a slice (3), `shift = BY` (3), `@Inject` at a `NEW`, a comparison in an expression, `super` of an interface's default, `@WrapMethod` with `@Share`, calls of more than 9 values.
3. Embroidery's smaller leftovers: screens' keyboard and mouse events (`ScreenKeyboardEvents`, `ScreenMouseEvents`), the whole permission API.
4. Fabric Language Kotlin as a library mod, so Veinminer, Zoomify and other Kotlin mods can run.
5. Readable names in the report on obfuscated versions.
6. Lensing's particle pipelines on 26.4: translucent particles are drawn there in stages (order-independent transparency), each stage with a pipeline of its own; Lensing needs a pipeline per stage from a mod's one shader. Until then they draw the game's way on 26.4.
7. The other loaders' libraries after Embroidery (below).
8. Create, the boss.

#### The other loaders' libraries, in MiracleLoader's words

Hronosin's proposal, for the most thorough trolling yet. A mod calls its loader's API too (events, registries, networking), and its translated mixins won't get it far without one. So each loader's library comes back as an official MiracleLoader library: the classes and methods the mods know, written on MiracleToolChain and RGCT inside. Their mods run, and everything is still written in MiracleLoader's language.

- **Miracle Embroidery**: Fabric API (Fabric: fabric, so embroidery).
- **Miracle Mosaic**: the Quilt Standard Libraries (Quilt: quilt, so mosaic). Quilt runs Fabric mods, so this one mostly stands on Embroidery.
- **New Forging Miracle**: NeoForge's API.
- **Blacksmith's Miracle**: Forge's API.

Order, by how many mods each would bring: Embroidery, Mosaic, New Forging, Blacksmith's. Each is written fresh against the API the mods call. Code taken from the originals would keep its license (Fabric API and QSL: Apache 2.0; Forge and NeoForge: LGPL 2.1), and none of their names or logos go on ours.

## Proposed earlier

- **A WINE for other loaders' mods** (Hronosin, 2026-12-12): growing Embroidery as first planned, the way WINE grew. OPWGB is the translating half (closer to Rosetta 2: mixins translated once, ahead of time, and cached), Embroidery the reimplemented API. Lessons taken from WINE: behaving like the original matters more than elegance; a module is done whole once a mod touches it, not one method at a time; Embroidery stands on MiracleToolChain where the meaning is the same (so both kinds of mod share one machinery and Penrose's conflict rules), with hooks of its own where Fabric's exact timing matters. A public compatibility list (WineHQ's AppDB, ProtonDB) from the scouted jars: what runs, what translates, what's missing. Settled with Hronosin (2026-12-12): module by module, a module whole once a mod needs it; porting the whole of each API is for much later. The compatibility list is there since 1.25.1: [COMPATIBILITY.md](COMPATIBILITY.md), a mod in "Runs" only once it has run.
- **The layers, as a rule for where things go** (Hronosin, 2026-12-13): MiracleToolChain is the standard library (what other loaders' base APIs give: basic interactions, buckets, new fluids, registries, events), small primitives that compose. Event Horizon is the tricks that are hard to build, grown out of MTC's primitives, not beside them. Embroidery is other loaders' APIs, translated onto MTC where the meaning is the same. So: a primitive many things need goes to MTC; something with opinions, built of primitives, goes to EH (and if EH needs a primitive MTC lacks, MTC gets it first); another loader's API goes to Embroidery, standing on MTC.
- **Fluids, in MiracleToolChain and Event Horizon, not a library of their own** (Hronosin, 2026-12-13; MTC's and EH's parts done in 1.27, Embroidery's still to come): MiracleLoader's own mods get fluids from MTC and EH, as they get the rest, not from a separate library: the basics (new fluids, how they're drawn, buckets, interactions) in MTC, the tricks built of them in EH (by the layers rule above). Fabric API's fluid modules (`FluidRenderHandler`, `FluidRendering`, the fluid parts of the transfer API) stay in Embroidery, the same as all of Fabric API, standing on MTC's fluids where the meaning is the same (the WINE rule above), so both kinds of mod share one machinery. Comes when the renderer round reaches fluids (Sodium needs `FluidRendering`).
- **Time tricks, in MiracleToolChain's experimental channel** (Hronosin, 2026-12-12): the game's time and ticks as something mods play with. Slowing or speeding the tick rate for a while, time running at its own speed in an area or for one entity, freezing a block's or a mob's ticks, scheduled moments of the day as events. Experimental first, as Quasar was, since mods fighting over one clock need merge rules (Penrose's, probably). Done in 1.27, split by the layers rule (MTC has no experimental channel of its own): the primitives in MTC (the whole game's tick rate, `Joshua`, merged by Penrose's rules; the day's moments as omens), the tricks in Event Horizon's experimental channel (`Dilation`: time of its own in an area or for one entity, frozen included). Scheduled block ticks (redstone, fluids) keep the world's time for now.

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
