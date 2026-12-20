package foreverlive.modid.domain.economy.work;

import java.util.Objects;
import java.util.UUID;

/** Stable identity of an agreement between an issuer and a worker. */
public record WorkContractId(UUID value) {
    public WorkContractId {
        Objects.requireNonNull(value, "value");
    }

    public static WorkContractId random() {
        return new WorkContractId(UUID.randomUUID());
    }
}
