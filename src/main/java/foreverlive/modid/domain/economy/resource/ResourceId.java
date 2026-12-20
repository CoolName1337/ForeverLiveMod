package foreverlive.modid.domain.economy.resource;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Stable, Minecraft-independent identity of an economic good.
 *
 * <p>The identifier is namespaced (for example, {@code minecraft:oak_log}).
 * Domain code treats it as an opaque key; adapters decide how it maps to
 * physical items or abstract goods.</p>
 */
public record ResourceId(String value) {
    private static final Pattern VALID_ID = Pattern.compile(
            "[a-z0-9_.-]+:[a-z0-9/._-]+"
    );

    public ResourceId {
        Objects.requireNonNull(value, "value");
        if (!VALID_ID.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid resource id: " + value);
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
