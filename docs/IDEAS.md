# Ideas and proposals

Hronosin's ideas for MiracleLoader, including the wilder ones, written down here instead of being taken on the spot. Work goes by priority: the most important first. An idea moves to the roadmap in the README once it's being built.

## In progress

### OPWGB: Old Problems Will Go Back

Run Fabric and Forge mods on MiracleLoader by carrying their mappings and turning their mixins into RGCT, extending RGCT instead of hosting Mixin. Create is the boss at the end.

Scouting covered the 30 most popular Fabric mods for 26.3 and both builds of Create. RGCT covered 35% of their injections as it was, and 86% with small additions. Done, in order of how often mods need it:

- [x] 1.12: grafts (interfaces and fields on game classes, needed by 28 of the 30 mods)
- [x] 1.13: hooks at a call (`@Inject(at = @At("INVOKE"))`)
- [x] 1.14: `wrap`, `modifyArg`, `modifyResult` (`@WrapOperation`, `@ModifyArg`, `@ModifyExpressionValue`, `@WrapWithCondition`: about 500 uses)

Next, by priority:

1. Reaching the game's private fields and methods: `@Shadow` and `@Accessor`/`@Invoker` (about 1,300 uses, the most common lines of all). This is access, not hooking.
2. Hooks on field reads and writes (`@Redirect`/`@WrapOperation`/`@ModifyExpressionValue` at `FIELD`, `@Inject` at `FIELD`: about 70 uses).
3. Reading a method's locals in a hook, read only (`@Local`: about 490 uses, mostly alongside other injections).
4. An nth for `redirect` and `wrap` (Mixin's `ordinal`).
5. Starting values for graft fields.
6. The translator itself: a mixin jar's annotations in, RGCT registrations out. Then Fabric API, then Create.

## Proposed earlier

- **Just Boring Sand**: sand as a cellular automaton.
- **Curse of Insomnia**: sleeping in the daytime. Oversleeping is punished by hallucination phantoms that burn only at night, and night sleep is never skipped.
- **Pitching to a Minecraft YouTuber** (Nerkin, say) once the QoL and optimization mods are ready.
- **1.16.5 and older**: technically possible, but only on real demand. That's Forge and Fabric turf.
