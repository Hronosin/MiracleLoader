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

Next, by priority:

1. What the scouted jars need most, for the translator: access wideners (17 jars; RGCT can open members the way `@Henshin` drops `final`), jars inside jars (a nested Fabric mod is one more mod to translate), `@Local` parameters and `@Inject` at a call (RGCT has both; the translator doesn't use them yet), static limbs, `@ModifyConstant`, `@At("NEW")`, calls to what a mixin inherits.
2. Readable names in the report on obfuscated versions.
3. Lensing's particle pipelines on 26.4: translucent particles are drawn there in stages (order-independent transparency), each stage with a pipeline of its own; Lensing needs a pipeline per stage from a mod's one shader. Until then they draw the game's way on 26.4.
4. The other loaders' libraries, as official MiracleLoader libraries (below), Fabric's first: the scouted mods are Fabric's. AppleSkin is the first Embroidery would bring.
5. Create, the boss.

#### The other loaders' libraries, in MiracleLoader's words

Hronosin's proposal, for the most thorough trolling yet. A mod calls its loader's API too (events, registries, networking), and its translated mixins won't get it far without one. So each loader's library comes back as an official MiracleLoader library: the classes and methods the mods know, written on MiracleToolChain and RGCT inside. Their mods run, and everything is still written in MiracleLoader's language.

- **Miracle Embroidery**: Fabric API (Fabric: fabric, so embroidery).
- **Miracle Mosaic**: the Quilt Standard Libraries (Quilt: quilt, so mosaic). Quilt runs Fabric mods, so this one mostly stands on Embroidery.
- **New Forging Miracle**: NeoForge's API.
- **Blacksmith's Miracle**: Forge's API.

Order, by how many mods each would bring: Embroidery, Mosaic, New Forging, Blacksmith's. Each is written fresh against the API the mods call. Code taken from the originals would keep its license (Fabric API and QSL: Apache 2.0; Forge and NeoForge: LGPL 2.1), and none of their names or logos go on ours.

## Proposed earlier

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
