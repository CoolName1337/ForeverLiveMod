package foreverlive.modid.domain.economy.work;

import java.util.Objects;
import java.util.UUID;

/** Stable identity of a shared economic or community objective. */
public record WorkProjectId(UUID value) {
    public WorkProjectId {
        Objects.requireNonNull(value, "value");
    }

    public static WorkProjectId random() {
        return new WorkProjectId(UUID.randomUUID());
    }
}
