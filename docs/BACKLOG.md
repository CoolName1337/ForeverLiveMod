# Backlog
Statuses: proposed, ready, active, blocked, verified. Initial items are proposed until audited. Select active work first; then highest-priority ready item. Each item must have acceptance criteria, dependencies and evidence before marking verified.
| ID | Priority | Slice | Acceptance |
|---|---|---|---|
| WG-01 | P0 | Audit and finish current world-gen integration | Inspect current branches/PRs; identify gaps; deterministic playable generation, build and documented manual test |
| WG-02 | P0 | Tall-world performance and minerals | Validate 1024+ height feasibility, seam consistency, mineral distribution, generation time and memory against baseline |
| SIM-01 | P1 | Stable identity and persistence | Save/reload and loaded/unloaded transition tests; no duplicate actors |
| NPC-01 | P1 | Independent survival | NPC acquires food, shelter and rest using existing actions; scenario tests and dashboard evidence |
| ECO-01 | P1 | Material production | Resource extraction through crafting with conserved inventory and failure handling |
| BUILD-01 | P2 | Autonomous shelter construction | Materials delivered and consumed, valid placement, resumable work |
| SET-01 | P2 | Settlement founding | Individuals coordinate jobs and shared resources; persistence and bounded scheduling |
| SOC-01 | P2 | Social development | Persistent relationships and meaningful interactions |
| TRADE-01 | P3 | Trade | Conserved transfers, prices and route constraints |
| POL-01 | P3 | Governance and diplomacy | State transitions and resource-backed decisions |
| AI-01 | P2 | Voice latency | Measure 20 utterances; target median release-to-first-audio under 1s; cancellation and matching text/audio |
Do not implement every row blindly: reconcile with code and existing issues first. Split large slices into testable milestones, retain IDs, record blockers and evidence.
