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

Next, by priority:

1. Readable names in the report on obfuscated versions.
2. The translator itself: a mixin jar's annotations in, RGCT registrations out. Then Fabric API, then Create.

## Proposed earlier

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
