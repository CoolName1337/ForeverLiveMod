# RFC: Physical World Simulation

Status: Draft / proposal
Date: 2026-12-26

## Vision
ForeverLive is a living medieval fantasy world, not merely vanilla Minecraft with intelligent NPCs. Material complexity should create natural demand for specialization, trade, cooperation and institutions. Players may live independently, but cannot efficiently master every profession simultaneously. The world continues without them.

## Goals and non-goals
- Physically plausible, observable and consistent processes shared by players and NPCs.
- Meaningful decisions, risk, logistics, skill and material quality rather than repetitive clicking or arbitrary level gates.
- Preserve survival as a viable choice; society should be attractive, not mandatory.
- No full molecular simulation, global rigid-body physics or requirement to simulate every block every tick.
- Magic and dragons are part of the world, not exceptions that invalidate its economy.

## Simulation layers
Physical (geology, mass, heat, strength, climate) → material (objects, tools, production, construction) → economic (scarcity, transport, specialization) → social (settlements, institutions, politics). Magic interacts with all layers under explicit rules.

## Materials and objects
Define data-driven material properties: density, hardness, toughness, thermal capacity/conductivity, phase transitions, moisture, corrosion and combustion where relevant. Objects carry composition, quantity, dimensions, condition, temperature and quality. Preserve material accounting, including waste and byproducts. Use individual identity only where meaningful; homogeneous bulk materials may be aggregated.

## Hands, storage and logistics
Replace unrestricted inventory with explicit locations: left/right hand, pockets, belt, sheath, backpack, containers and world placement. Enforce mass, volume, shape, access and grip constraints. Two-handed objects occupy both hands; heavy objects may require multiple carriers, carts or animals. Load affects movement and fatigue. Transfers must be atomic and conserve quantities. Provide accessible UI and bulk handling to avoid tedious micromanagement.

## Geology and extraction
Generate deterministic regional lithology, strata, faults, mineral veins, surface indicators and groundwater. Resource distribution should influence settlement location and trade. Mining uses discrete tool strikes, persistent damage and fracture, tool wear, material resistance and fatigue rather than holding a button until a block disappears. Excavation changes structural support; unstable roofs can collapse. Supports, geological observation and safer mining techniques mitigate risk. Preserve chunk-boundary consistency.

## Structural simulation and construction
Model foundations, supports, spans, connections, load and material strength with bounded local approximations. Recalculate affected regions after changes; avoid global per-tick scans. Construction is staged: planning, foundation, frame, walls, floors and roof. Materials must be delivered and physically assembled; multiple workers can cooperate. Blueprints describe requirements, dependencies and work sites rather than instantly spawning buildings. Weathering and damage permit maintenance and repair.

## Thermal and material processes
Represent heat transfer, fuel, airflow, combustion, drying, cooling and relevant phase changes. Use simplified calibrated models and event-driven updates. Workstations provide physical capabilities rather than magical recipes. Processes consume inputs and energy, produce outputs and waste, and can fail or be interrupted.

## Vertical slice: sword
1. Prospect for iron-bearing formations.
2. Extract ore with individual strikes, managing wear, fatigue and roof stability.
3. Sort and transport ore using realistic containers and carriers.
4. Prepare ore and charcoal; operate a bloomery with airflow and heat; separate slag and consolidate the bloom.
5. Prepare suitable metal, heat and forge a blade through successive operations.
6. Where appropriate for steel, perform hardening and tempering; incorrect treatment affects quality.
7. Produce and assemble guard, grip and pommel; sharpen and finish.
8. Result has material composition, geometry, condition, quality and economic value.

This is a gameplay abstraction, not a historically exhaustive metallurgy specification.

## Other crafts
Woodworking: saw, split, plane, join. Stoneworking: fracture, shape, polish. Pottery: form, dry, fire. Leather: clean, tan, cut. Textiles: spin, weave, dye. Farming: soil, moisture, seasons, fertility and crop rotation. Cooking: preparation, heat, preservation and spoilage. Each craft composes shared operations; skill affects efficiency and quality rather than imposing arbitrary level locks.

## Magic and dragons
Magic introduces additional laws with explicit energy sources, costs, knowledge, constraints and risks. Magical heating or transport may offer alternative production technologies but must retain tradeoffs and resource accounting. Dragons need plausible ecology: food, territory, shelter, growth and reproduction. Intelligent dragons may interact socially; their presence changes logistics, defense, trade and politics. Exact magical laws and dragon biology remain open design questions.

## Architecture
Proposed domain boundaries: materials, physical objects, storage/logistics, physical operations, geology, structural simulation, thermal simulation, production processes, construction and ecology. Keep responsibilities narrow; do not build a universal god object or separate bespoke engine for every craft. Compose operations such as strike, cut, heat, move, join and deform. Players and NPCs use the same validated domain operations through Minecraft adapters. Integrate NPC work with the existing desire/action system; avoid introducing a parallel behavior engine. Minecraft world mutations occur on the appropriate game thread. Persistence and adapters must preserve domain invariants.

## Performance
Use sparse state, dirty regions, bounded queues, event-driven recalculation and simulation levels of detail. Distant production may be aggregated while preserving resources, elapsed time and constraints; reconcile on activation without duplicating items. Define tick budgets and benchmark crowded settlements, mines and construction sites. Avoid expensive work on the game thread; validate snapshots before applying asynchronous results.

## Roadmap
1. Materials and physical objects.
2. Hands, containers, mass and transfers.
3. Tools and physical operations.
4. Geology, mining and local structural stability.
5. Thermal simulation and metallurgy.
6. End-to-end sword vertical slice and reusable production processes.
7. Construction and logistics expansion.
8. Agriculture, ecology and other crafts.
9. Fluids, mechanisms and magic extensions.

## Acceptance criteria
- Player and NPC can perform the same sword production chain under the same constraints.
- No duplication or unexplained loss during transfers, interruption, save/load or chunk transitions.
- Tool strikes and structural support have observable consequences.
- Temperature and material quality affect production outcomes.
- Heavy cargo creates meaningful transport choices.
- Benchmark and tune simulation cost; gameplay tests distinguish interesting complexity from repetitive labor.

## Open questions
Inventory UI and vanilla compatibility; time compression; physical units and calibration; simulation granularity; world generation migration; multiplayer synchronization; magic rules; accessibility and difficulty presets. Audit existing code before choosing concrete class names or claiming implementation status.
