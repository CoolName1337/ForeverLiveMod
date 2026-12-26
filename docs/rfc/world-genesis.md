# RFC: World Genesis
Status: Experimental opt-in Minecraft generator integrated; runtime gameplay validation and full hydrology remain outstanding.

## Implementation audit (2026-12-26)
Implemented in the current branch:
- deterministic, seed-based column sampling for elevation, temperature, moisture and continentality;
- deterministic climate-to-biome classification (ocean, beach, plains, forest, taiga, tundra, desert, savanna, swamp and mountain classes);
- local D8 downhill-flow and runoff-potential estimates (not yet basin accumulation or river carving);
- biome-aware chunk surface materials (grass, sand, mud and snow) with a Minecraft block-state mapping;
- chunk-local surface plans and a Minecraft block-state adapter;
- registered `forever_live:world_genesis` ChunkGenerator codec and an opt-in `forever_live:world_genesis` world preset for newly created worlds;
- deterministic world-seed derivation from Minecraft's RandomState, bounded 128-chunk terrain cache and bedrock floor;
- deterministic, coarse ellipsoidal mineral candidates;
- configurable domain height profiles.

Not implemented yet:
- a custom Minecraft BiomeSource mapping the domain biome classes to registered biome holders; current preset delegates biome placement to the vanilla overworld multi-noise source;
- basin-wide drainage accumulation, connected rivers, lakes, depression filling and erosion;
- climate refinement, soil fertility, vegetation and ecological suitability;
- tectonic provinces, lithology and fault-aware mineral placement;
- cave generation and a finite macro-world boundary contract;
- diagnostic map export, multi-seed distribution tests and performance benchmarks.

The custom generator is registered and selectable through the `World Genesis` world preset when creating a new world. Existing worlds are unaffected. The generator currently materializes the experimental terrain sampler into chunks, delegates biome placement to the vanilla overworld multi-noise source, and intentionally disables cave carving. CI `./gradlew build` has passed for the generator implementation; an in-game world-creation smoke test is still required before treating it as production-ready.

## Objective
Generate geographically coherent medieval fantasy worlds capable of sustaining civilizations, trade, agriculture and geopolitical competition. Preserve Minecraft chunk storage, networking and rendering where practical.

## Architecture
Keep a deterministic geography domain independent of Minecraft APIs. Minecraft chunk and biome adapters consume immutable geography queries. Audit existing modules before selecting packages or integration signatures.

Generation pipeline:
1. Continental masks and approximate tectonic provinces.
2. Lithology, faults, mountain ranges and elevation.
3. Preliminary climate and runoff.
4. Drainage basins, depression handling, flow accumulation, rivers and erosion.
5. Refined climate, soil fertility, vegetation and ecological suitability.
6. Geological resource deposits and cave systems.
7. Local terrain sampling and Minecraft chunk materialization.

Use a finite configurable macro-world for the initial prototype; define boundary behavior explicitly. Use deterministic seed/version metadata, stable coordinates and cross-region drainage contracts. Never generate full block maps for the entire continent.

## Parallel work packages
A: Geography domain and deterministic seed/configuration.
B: Terrain, tectonic approximation and geology.
C: Hydrology, drainage and erosion.
D: Climate, soil and ecological suitability.
E: Offline map renderer and diagnostics.
F: Minecraft adapter, after domain contracts and map validation.
G: Civilization-facing geographic queries (water, resources, fertility, transport cost); no settlement simulation duplication.

A establishes interfaces before B–E proceed independently. F and G depend on stable query contracts.

## Milestones
M1: Offline reproducible map with continents, elevation, climate and drainage.
M2: Geology, resource distribution, soil and settlement suitability.
M3: Minecraft experimental world preset, opt-in for new worlds only.
M4: Caves, terrain stability integration and performance tuning.

## Performance and correctness
Use compact primitive arrays for macro maps, bounded regional caches and lazy chunk generation. Avoid per-block global simulation. Benchmark generation latency, peak heap, cache growth and chunk throughput. Validate deterministic results independent of generation order, seamless chunk boundaries, downhill drainage except explicitly modeled lakes, and resource distributions. Test multiple seeds and export diagnostic PNG maps. Keep generator version pinned per world. Existing worlds must remain unchanged unless an explicit migration is designed.

## Initial scope
No dynamic global tectonics, real-time planetary erosion, full fluid simulation or automatic migration. Realism is an approximation to be evaluated against geography and gameplay, not a promise of exact Earth physics.

## Integration
Coordinate with physical-world simulation RFC and existing NPC desire/action architecture. Geography exposes facts; settlement and economy domains decide how to use them. No code implementation or performance results are claimed by this RFC.
