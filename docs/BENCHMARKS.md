# Benchmarks
No measurements recorded by documentation bootstrap. Establish baseline before optimization; do not invent values.
## Protocol
Record commit, JVM/flags, hardware, OS, Minecraft/Fabric versions, seed, world height, view/simulation distance, workload, warmup, sample count and commands. Compare identical configurations; report median and p95 where meaningful.
## Workloads
- World generation: fixed seed set, cold/warm chunk generation, chunks/s, p50/p95 latency, peak heap and seam/determinism checks; compare supported heights including 1024+ only when feasible.
- Simulation: controlled populations and loaded/unloaded regions, MSPT/TPS, CPU, allocations, heap and save/load time.
- NPC actions: completion rate, time to food/shelter, inventory conservation and failure reasons.
- Voice: 20 utterances, release-to-first-audio median target <1s, STT/LLM/TTS timings, cancellation and text/audio consistency.
## Results template
Date | commit | workload | environment | baseline | result | delta | raw evidence | verdict
Record raw logs or reproducible artifact paths. Set explicit regression thresholds after baseline; never silently change them.
