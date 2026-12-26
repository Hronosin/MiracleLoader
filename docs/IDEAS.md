# Ideas and proposals

Hronosin's ideas for MiracleLoader, including the wilder ones, written down here instead of being taken on the spot. Work goes by priority: the most important first. An idea moves to the roadmap in the README once it's being built.

## In progress

### OPWGB: Old Problems Will Go Back

Run Fabric and Forge mods on MiracleLoader by carrying their mappings and turning their mixins into RGCT, extending RGCT instead of hosting Mixin. Create is the boss at the end.

Scouting covered the 30 most popular Fabric mods for 26.3 and both builds of Create. RGCT covered 35% of their injections as it was, and 86% with small additions. What's done, version by version, is in [NOTES.md](NOTES.md).


Next, by priority:

1. Embroidery's next rounds, module by module, each whole (its member list taken from Fabric's jar; `miracle lacuna` says what a mod misses member by member, the self-test's coverage lines how much of each module is here), by what the scouted jars miss: the rest of networking (configuration and login phases, entity tracking events), custom ingredients, data attachments, biome modifications, the rest of the renderer (moving blocks' emitted quads, `FabricOrderedSubmitNodeCollector`), the permission API. Each comes when a mod needs it. Each round also runs on the real Fabric (the bench's `realfabric`) and must give the same output.
2. What the scouted jars still need of the translator: More Culling's `@ModifyArg` in a lambda and its anonymous class reaching its mixin's methods; a public method named as an invoker. And Fabric API's permission/v1 (Veinminer 2.14.1).
3. The rest of OPWGB's dispatcher compiled in, as `@Overwrite` and `@Redirect` are since 1.41: `@Inject` (a `CallbackInfo` made in place, the cancel checked in place), `@WrapOperation`, `@ModifyExpressionValue`, handlers with `@Local`s. Lithium and Sodium keep Fabric's pace without it; heavier mods may not.
4. Fabric Language Kotlin as a library mod, so Veinminer, Zoomify and other Kotlin mods can run.
5. Readable names in the report on obfuscated versions.
6. Lensing's particle pipelines on 26.4: translucent particles are drawn there in stages (order-independent transparency), each stage with a pipeline of its own; Lensing needs a pipeline per stage from a mod's one shader. Until then they draw the game's way on 26.4.
7. The other loaders' libraries after Embroidery (below).
8. Create, the boss.

For 1.45, a break from OPWGB (Hronosin's idea; 1.44 is OPWGB and bug fixes again): states for the toolchain: a general state machine, not one for abilities: of anything (an entity, a block entity, a world, a mod's own object), states and events of the mod's own types, guards, hooks on enter, exit and tick, timers. Keys, sync to clients, Molang queries for animations and saving are optional bindings on top, each its own small piece. With it, optional storage of a mod's own data in files (per world and per instance, written atomically), past the scoreboard's whole numbers.

#### The whole of Fabric API, and Fabric API's ideas made easier

Hronosin's proposal (2026-12-24). Architectury needs nearly all of Fabric API (87 classes of 118 the scouted mods miss, by `miracle lacuna`), so instead of module by module as mods ask, Embroidery takes Fabric API whole, each module checked against Fabric's jar and the real Fabric as the lifecycle and interaction events are. The order: what real mods need first (Lithium: lookup and transfer; Sodium: fluid rendering, the submit API, block tints; Jade and JEI: screen input events, recipe sync, packet context, item extras), then the rest, Architectury last, running whole.

And the second half: Fabric API has some genuinely convenient ideas (transactions in the transfer API, the API lookup, phases of events, data attachments). Take them into MiracleToolChain and Event Horizon by the layers rule, made easier than Fabric made them: no boilerplate a library can do, MiracleLoader's names (churchly, each with its plain alias), and Fabric's own versions in Embroidery mapped onto them, as Fabric's content registries already are onto the Sacraments.

#### The other loaders' libraries, in MiracleLoader's words

Hronosin's proposal, for the most thorough trolling yet. A mod calls its loader's API too (events, registries, networking), and its translated mixins won't get it far without one. So each loader's library comes back as an official MiracleLoader library: the classes and methods the mods know, written on MiracleToolChain and RGCT inside. Their mods run, and everything is still written in MiracleLoader's language.

- **Miracle Embroidery**: Fabric API (Fabric: fabric, so embroidery).
- **Miracle Mosaic**: the Quilt Standard Libraries (Quilt: quilt, so mosaic). Quilt runs Fabric mods, so this one mostly stands on Embroidery.
- **New Forging Miracle**: NeoForge's API.
- **Blacksmith's Miracle**: Forge's API.

Order, by how many mods each would bring: Embroidery, Mosaic, New Forging, Blacksmith's. Each is written fresh against the API the mods call. Code taken from the originals would keep its license (Fabric API and QSL: Apache 2.0; Forge and NeoForge: LGPL 2.1), and none of their names or logos go on ours.

## Proposed earlier

- **Ties between `set`s, settled instead of stopping the game** (Hronosin, 2026-12-23): today two mods that `set` one value to different things at the same priority are a conflict, and the game stops naming both (the rule is in RGCT's conflicts and in Blessings' and Penrose's merge rules). Broader merge rules would let more of those ties settle themselves, still the same in any load order, still reported. Ways to look at:
  - a merge the value declares: a number's `max`, `min` or mean, a flag's `any` or `all`, a list's union; the owner of a Penrose value picks it, the library picks it for a Blessing, a hook can give one with its `set`;
  - a weaker word than `set`: `suggest` (taken only if nobody `set`s) and `insist` (a `set` that asks to win ties, so two `insist`s still conflict);
  - one mod yielding: `yieldTo("other-mod")`, or a mod that depends on another going after it;
  - the player as the judge: a tie that nothing above settles is written to `config/miracle/ties.toml` with both values, and the player's pick there settles it on the next start; until then the game stops as now, the message saying where to choose.

  Whatever settles a tie says so in the startup report and the Telescope, so a mod that lost knows why.
- **Integrations with Discord, Twitch and the rest, by permission** (Hronosin, 2026-12-23): MiracleToolChain and Event Horizon give mods the outside world: Discord's rich presence and a channel's messages, Twitch's chat, polls, bits and channel points, and more as they come. In MTC the basics: an `Integration` a mod asks for, the player's permission for it (per mod, per service and per what it does: "show my game in Discord", "let Twitch chat spawn mobs"), granted once in a screen, listed and taken back in `/miracle integrations`, nothing connecting before. In Event Horizon the fun built of them: chat votes for the next weather, channel points that summon a creeper behind the streamer, a Discord message when a friend's world is open. The permission screen trolls the others' consent: no 40-page terms, one line per thing the mod will do, in plain words, with "No" as the default button. What it can't be, and the README says so as for the security manager: a cage. A mod is code in the same JVM and could open a socket itself; the permission is the honest mods' way to ask and the player's place to see who asked, and the tokens stay with the loader, never handed to a mod, so a mod that wants them has to steal them in plain sight.
- **Germanic Native Language** (Hronosin, 2026-12-23): bureaucracy as an API, for trolling. The joke is in the name: in Germany the native language is legalese, and Forge and Fabric speak it fluently. They make a mod fill in forms before anything happens: `DeferredRegister` and `RegistryObject`, `@Mod.EventBusSubscriber(bus = Bus.MOD)` and `@SubscribeEvent`, `enqueueWork` in `FMLCommonSetupEvent`, `Registry.register(BuiltInRegistries.ITEM, ResourceKey.create(...), new Item(new Item.Properties().setId(ResourceKey.create(...))))`. GNL brings that home to MiracleToolChain and Event Horizon in the language of statutes and offices (English words, like the rest of the code). Every form ends in the same one-line call MTC already has. That's the punchline: even filled in triplicate, MiracleLoader's way is shorter than theirs. A first draft of the words:
  - `ApplicationForm`: `ApplicationForm.forItem("ruby")` fills in what `Creation.item("ruby")` takes in one go, field by field, in triplicate (`.copy(1)`, `.copy(2)`, `.copy(3)`, which must agree). Nothing is registered until it is `.stamp()`ed, `.countersign()`ed and `.file()`d. The `CaseNumber` it returns is the `RegistryObject`.
  - `@Jurisdiction`: names the office (`Office.MOD`, `Office.GAME`) whose events a class may hear, Forge's two buses as two offices. An event delivered to the wrong office comes back as `NotOurDepartmentException`: "Your matter does not fall within the competence of this office. Please apply to the Office of the Game (Section 2)."
  - `ImplementingRegulation`: the setup phases as regulations, each one `promulgate`d in order, every rule numbered (§ 1(2) sentence 3). Work filed in the wrong phase is refused, quoting the paragraph it breaks.
  - `Clerk`: checks every form. The refusals are as polite and as long as the real thing, cite their legal basis, and still say exactly what to fix: the project's error style, in legalese. Every decision states its `processingTime()`: always 0 working days, with a notice of the right to object (`Objection`, which is always upheld).
  - In Event Horizon, the same for its tricks: a building permit (`BuildingPermit`) for a `Quasar` light, an application to change the clocks (`DaylightSavingApplication`) for `Dilation`.

  Where it goes: in Event Horizon's experimental channel first (everything else in MTC and EH is bound by the 1.x promise, so a joke API waits there until its words settle). It never replaces the plain calls; it's a second door into the same rooms. Like everything else, it gets tests that prove each form ends in exactly what the plain call does.
- **A WINE for other loaders' mods** (Hronosin, 2026-12-12): growing Embroidery as first planned, the way WINE grew. OPWGB is the translating half (closer to Rosetta 2: mixins translated once, ahead of time, and cached), Embroidery the reimplemented API. Lessons taken from WINE: behaving like the original matters more than elegance; a module is done whole once a mod touches it, not one method at a time; Embroidery stands on MiracleToolChain where the meaning is the same (so both kinds of mod share one machinery and Penrose's conflict rules), with hooks of its own where Fabric's exact timing matters. A public compatibility list (WineHQ's AppDB, ProtonDB) from the scouted jars: what runs, what translates, what's missing. Settled with Hronosin (2026-12-12): module by module, a module whole once a mod needs it; porting the whole of each API is for much later. The compatibility list is there since 1.25.1: [COMPATIBILITY.md](COMPATIBILITY.md), a mod in "Runs" only once it has run.
- **The layers, as a rule for where things go** (Hronosin, 2026-12-13): MiracleToolChain is the standard library (what other loaders' base APIs give: basic interactions, buckets, new fluids, registries, events), small primitives that compose. Event Horizon is the tricks that are hard to build, grown out of MTC's primitives, not beside them. Embroidery is other loaders' APIs, translated onto MTC where the meaning is the same. So: a primitive many things need goes to MTC; something with opinions, built of primitives, goes to EH (and if EH needs a primitive MTC lacks, MTC gets it first); another loader's API goes to Embroidery, standing on MTC.
- **Fluids, in MiracleToolChain and Event Horizon, not a library of their own** (Hronosin, 2026-12-13; MTC's and EH's parts done in 1.27, Embroidery's still to come): MiracleLoader's own mods get fluids from MTC and EH, as they get the rest, not from a separate library: the basics (new fluids, how they're drawn, buckets, interactions) in MTC, the tricks built of them in EH (by the layers rule above). Fabric API's fluid modules (`FluidRenderHandler`, `FluidRendering`, the fluid parts of the transfer API) stay in Embroidery, the same as all of Fabric API, standing on MTC's fluids where the meaning is the same (the WINE rule above), so both kinds of mod share one machinery. Comes when the renderer round reaches fluids (Sodium needs `FluidRendering`).
- **Time tricks, in MiracleToolChain's experimental channel** (Hronosin, 2026-12-12): the game's time and ticks as something mods play with. Slowing or speeding the tick rate for a while, time running at its own speed in an area or for one entity, freezing a block's or a mob's ticks, scheduled moments of the day as events. Experimental first, as Quasar was, since mods fighting over one clock need merge rules (Penrose's, probably). Done in 1.27, split by the layers rule (MTC has no experimental channel of its own): the primitives in MTC (the whole game's tick rate, `Joshua`, merged by Penrose's rules; the day's moments as omens), the tricks in Event Horizon's experimental channel (`Dilation`: time of its own in an area or for one entity, frozen included). Scheduled block ticks (redstone, fluids) keep the world's time for now.

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
