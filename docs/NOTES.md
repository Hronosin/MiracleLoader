# Plans

What's decided and comes next, in order. What's done is in the [changelog](../CHANGELOG.md); ideas not decided on yet, with their priority, are in [IDEAS.md](IDEAS.md).

## Next: 1.56, dimensions

Hronosin's idea (2027-01-02). Fabric API's `dimensions-v1` is left out of Embroidery; instead, by the layers rule, as the content registries stand on the Sacraments:

- *MTC, `Kingdoms` (plainly `Dimensions`)*: a dimension from code, its dimension type and level JSON made by MiracleToolChain and given as a built-in pack through `Canon`; ready shapes as the game's (like the overworld, a void, flat).
- *MTC, `Rapture` (plainly `Teleport`)*: moving a player or any entity to another dimension, where, facing where, at what speed.
- *Embroidery*: Fabric's `FabricDimensions` on MTC's.
- *Event Horizon, `Genesis` (plainly `WorldGen`)*: generation beyond the data files: noise settings, chunk generators, biome sources, later structures; and dimensions made and removed on a running server (Fabric has none; mods take Fantasy for it), for minigame instances and dungeons that come and go.

## Left open, to pick up when a mod needs it

From Architectury's season (1.55, [SPEC 8.58 to 8.60](SPEC.md#858-architectury-part-1-rendering-creative-tabs-menus-particles-since-1550-miracle-embroidery-023)):

- Registry sync: no id remapping. A mod registry's raw ids agree when both sides run the same mods in the same order.
- Data-driven biome modifiers (`biome/v1/data`), `NetherBiomes`, `TheEndBiomes`; the rest of `object-builder` (`FabricEntityType`, block entity builders, wood and block set types).
- `FabricLootTableBuilder.modifyPools` writes a final field by reflection: a later JDK with JEP 500 may refuse it.
- A mod using Fabric's creative tabs makes `Gameplay` warn about Embroidery's own `CreativeModeTabs#validate` hook.
- Fabric API 26.3's older `LevelRenderContext`; particles' `ParticleGroupRegistry` and `ParticleRenderEvents`.
- `miracle lacuna` reads only Fabric API's `api` packages: a mod reaching into `impl` (REI did) is found only when the game starts.

## Sacerdos Miraculi, later

- "Will this mod work?": `lacuna` and `exhume` behind a button.
- "What broke?": the last log read and the cause said plainly.
- A workshop tab (MiracleToolChain: making a mod from the hub).
- `--about` still calls itself the installer.
- No banners asking for anything ("с баннерами пока не будем наглеть").

## Someday

- Machina Temporis on 1.18.2, the floor: mapping lists, and example backports for Apocrypha (below 1.18.2 it should work, unchecked; not planned without a real need)
