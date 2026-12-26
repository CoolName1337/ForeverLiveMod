package foreverlive.modid.domain.economy.work;

import java.util.Objects;
import java.util.UUID;

/** Stable identity of a posted piece of work. */
public record WorkOfferId(UUID value) {
    public WorkOfferId {
        Objects.requireNonNull(value, "value");
    }

    public static WorkOfferId random() {
        return new WorkOfferId(UUID.randomUUID());
    }
}
