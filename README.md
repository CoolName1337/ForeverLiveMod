# ForeverLive

## Setup

Never mind

## License

This template is available under the CC0 license. Feel free to learn from it and incorporate it in your own projects.


## NPC simulation test build

### Dashboard

- Join a world with the mod installed.
- Look directly at an NPC and press the normal interact/use key to open the read-only simulation dashboard.
- Alternatively run `/foreverlive dashboard`.
- The dashboard shows loaded NPCs, active goals, need levels, goal arbitration traces, resource inventory snapshots, and recent events. Action start/completion/failure/cancellation events are included in the recent-events panel.

### Current autonomous behavior slice

NPCs can select goals from their needs and personality/decision state. The current playable action set includes:
- vanilla-navigation exploration;
- nearby dropped food/drink acquisition into the real NPC inventory;
- woodcutting through the existing resource/work action path;
- short NPC-to-NPC conversations that update the persistent directed social graph;
- existing survival behaviors for eating, drinking, sleeping, and safety.

This is an early simulation slice. Item acquisition does not yet mean autonomous farming/mining/crafting, and conversations do not yet implement dialogue trees or settlement-level coordination. Those are planned next stages.

### Testing suggestions

1. Spawn several NPCs in the same area and open the dashboard.
2. Observe the decision trace and recent events while needs change.
3. Drop edible food or potion items nearby and observe collection and inventory revision changes.
4. Keep multiple NPCs nearby long enough for social needs to trigger conversations; inspect action events and repeat conversations to observe relationship changes.
5. Observe exploration and survival behavior over a longer period.

