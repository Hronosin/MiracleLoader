# Ideas and proposals

Hronosin's ideas for MiracleLoader, including the wilder ones, written down here instead of being taken on the spot. Work goes by priority: the most important first. An idea moves to the roadmap in the README once it's being built.

## In progress

### OPWGB: Old Problems Will Go Back

Run Fabric and Forge mods on MiracleLoader by carrying their mappings and turning their mixins into RGCT, extending RGCT instead of hosting Mixin. Create is the boss at the end.

Scouting covered the 30 most popular Fabric mods for 26.3 and both builds of Create. RGCT covered 35% of their injections as it was, and 86% with small additions. What's done, version by version, is in [NOTES.md](NOTES.md).


Next, by priority:

1. Embroidery's next round, by what OPWGB says the scouted jars miss: item and tag extras injected into the game (`getCreatorNamespace`, `canBeEnchantedWith` with `EnchantingContext`, `getCraftingRemainder`, `TagKey.getName`, `DataComponentMap.Builder.contains`), the game asking them where Fabric's mixins make it; then chat and recipe-sync events (Jade, JEI, Architectury), the lookup and transfer APIs (Lithium), data attachments, biome modifications; the rest of the renderer (moving blocks' emitted quads, the submit API, fluid rendering: Sodium). Each comes when a mod needs it, a module whole once one does.
2. What the scouted jars still need of the translator: `@WrapMethod` with `@Share`, calls of more than 9 values, `@Local` at a constant (Lithium's `lithiumRandomTick`).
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

- **Germanic Native Language** (Hronosin, 2026-12-23): bureaucracy as an API, for trolling. Forge and Fabric make a mod fill in forms before anything happens: `DeferredRegister` and `RegistryObject`, `@Mod.EventBusSubscriber(bus = Bus.MOD)` and `@SubscribeEvent`, `enqueueWork` in `FMLCommonSetupEvent`, `Registry.register(BuiltInRegistries.ITEM, ResourceKey.create(...), new Item(new Item.Properties().setId(ResourceKey.create(...))))`. GNL brings that home to MiracleToolChain and Event Horizon, in long German compound words, and every form ends in the same one-line call MTC already has. That's the joke: even filled in triplicate, MiracleLoader's way is shorter than theirs. A first draft of the words:
  - `Antragsformular` (the application): `Antragsformular.fürGegenstand("ruby")` fills in what `Creation.item("ruby")` takes in one go, field by field. Nothing is registered until it is `.stempeln()` (stamped), `.gegenzeichnen()` (countersigned) and `.einreichen()` (filed). The `Aktenzeichen` (file number) it returns is the `RegistryObject`.
  - `Zuständigkeit` (jurisdiction): an annotation naming the office (`Amt.MOD`, `Amt.SPIEL`) whose events a class may hear, Forge's two buses as two offices. An event heard by the wrong office is returned with `NichtZuständigException`: "not our department, please apply to ...".
  - `Durchführungsverordnung` (implementing regulation): the setup phases as ordinances, each `Bekanntmachung` (announcement) published in order. Work done in the wrong phase is refused with the paragraph it breaks.
  - `Beamter` (the clerk): checks every form. The refusals are as polite and as long as the real thing, and say exactly what to fix: the project's error style, in the language of forms. `Bearbeitungszeit` (processing time) is always "0 Werktage" (0 working days).
  - In Event Horizon, the same for its tricks: a `Baugenehmigung` (building permit) for a `Quasar` light, a `Zeitumstellungsantrag` (application to change the clocks) for `Dilation`.

  Where it goes: in Event Horizon's experimental channel first (everything else in MTC and EH is bound by the 1.x promise, so a joke API waits there until its words settle). It never replaces the plain calls; it's a second door into the same rooms. Like everything else, it gets tests that prove each form ends in exactly what the plain call does.
- **A WINE for other loaders' mods** (Hronosin, 2026-12-12): growing Embroidery as first planned, the way WINE grew. OPWGB is the translating half (closer to Rosetta 2: mixins translated once, ahead of time, and cached), Embroidery the reimplemented API. Lessons taken from WINE: behaving like the original matters more than elegance; a module is done whole once a mod touches it, not one method at a time; Embroidery stands on MiracleToolChain where the meaning is the same (so both kinds of mod share one machinery and Penrose's conflict rules), with hooks of its own where Fabric's exact timing matters. A public compatibility list (WineHQ's AppDB, ProtonDB) from the scouted jars: what runs, what translates, what's missing. Settled with Hronosin (2026-12-12): module by module, a module whole once a mod needs it; porting the whole of each API is for much later. The compatibility list is there since 1.25.1: [COMPATIBILITY.md](COMPATIBILITY.md), a mod in "Runs" only once it has run.
- **The layers, as a rule for where things go** (Hronosin, 2026-12-13): MiracleToolChain is the standard library (what other loaders' base APIs give: basic interactions, buckets, new fluids, registries, events), small primitives that compose. Event Horizon is the tricks that are hard to build, grown out of MTC's primitives, not beside them. Embroidery is other loaders' APIs, translated onto MTC where the meaning is the same. So: a primitive many things need goes to MTC; something with opinions, built of primitives, goes to EH (and if EH needs a primitive MTC lacks, MTC gets it first); another loader's API goes to Embroidery, standing on MTC.
- **Fluids, in MiracleToolChain and Event Horizon, not a library of their own** (Hronosin, 2026-12-13; MTC's and EH's parts done in 1.27, Embroidery's still to come): MiracleLoader's own mods get fluids from MTC and EH, as they get the rest, not from a separate library: the basics (new fluids, how they're drawn, buckets, interactions) in MTC, the tricks built of them in EH (by the layers rule above). Fabric API's fluid modules (`FluidRenderHandler`, `FluidRendering`, the fluid parts of the transfer API) stay in Embroidery, the same as all of Fabric API, standing on MTC's fluids where the meaning is the same (the WINE rule above), so both kinds of mod share one machinery. Comes when the renderer round reaches fluids (Sodium needs `FluidRendering`).
- **Time tricks, in MiracleToolChain's experimental channel** (Hronosin, 2026-12-12): the game's time and ticks as something mods play with. Slowing or speeding the tick rate for a while, time running at its own speed in an area or for one entity, freezing a block's or a mob's ticks, scheduled moments of the day as events. Experimental first, as Quasar was, since mods fighting over one clock need merge rules (Penrose's, probably). Done in 1.27, split by the layers rule (MTC has no experimental channel of its own): the primitives in MTC (the whole game's tick rate, `Joshua`, merged by Penrose's rules; the day's moments as omens), the tricks in Event Horizon's experimental channel (`Dilation`: time of its own in an area or for one entity, frozen included). Scheduled block ticks (redstone, fluids) keep the world's time for now.

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
