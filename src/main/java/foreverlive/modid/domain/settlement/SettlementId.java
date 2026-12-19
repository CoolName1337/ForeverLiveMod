package foreverlive.modid.domain.settlement;

import java.util.Objects;
import java.util.UUID;

/** Stable identity of a settlement, independent of its name and Minecraft dimension runtime. */
public record SettlementId(UUID value) {
    public SettlementId {
        Objects.requireNonNull(value, "value");
    }

    public static SettlementId random() {
        return new SettlementId(UUID.randomUUID());
    }

    public static SettlementId parse(String value) {
        return new SettlementId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
