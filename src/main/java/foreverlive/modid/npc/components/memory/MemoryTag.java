package foreverlive.modid.npc.components.memory;

public enum MemoryTag {
    PLAYER,
    ENTITY,
    NPC,

    FRIENDLY,
    EVIL,
    THREAT,
    ITEM,

    FOOD,
    WATER,
    EMPTY,
    EMPTY_WATER,
    EMPTY_FOOD,

    BED,
    CHEST,

    DANGER,
    OCCUPIED,
    QUIET,

    HEARD,
    BERRY_BUSH, // Append-only: ordinal values are persisted in memory bitmasks.
    CROP,
    RIPE_CROP,
    FARMLAND,
}
