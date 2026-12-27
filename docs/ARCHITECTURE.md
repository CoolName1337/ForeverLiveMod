# Architecture guardrails
This is a target architecture, not a verified inventory of classes. Inspect existing RFCs, packages and tests before implementation.
- Domain: stable identities, needs, goals, actions, social relations, resources, settlements and simulation rules. No Minecraft API dependency where feasible.
- Application: orchestration, scheduling, persistence ports, commands and queries; bounded work budgets.
- Adapters: Minecraft entities, world access, navigation, networking, UI, storage and optional AI providers. World mutation on owning game thread; async work returns immutable results validated before application.
- World genesis: deterministic seed-driven data and sampling, Minecraft adapter separated from algorithms; test seams and save compatibility.
- NPC behavior: extend existing desires/actions, not a second behavior engine. Prefer capabilities over a closed actor-kind enum.
- Economy: explicit inventory transfers and material conservation; settlement coordination builds on individual actions.
- Persistence: stable IDs, versioned data, migration tests, unloaded-world simulation with bounded detail.
- AI: pluggable provider routing, unified credentials, cancellation, bounded payloads, consistent text/audio and no mandatory paid API.
Record deviations and tradeoffs in DECISIONS. Verify actual module boundaries before changing them.
