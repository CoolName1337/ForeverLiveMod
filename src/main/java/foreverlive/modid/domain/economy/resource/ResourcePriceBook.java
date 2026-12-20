package foreverlive.modid.domain.economy.resource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Current exchange values for goods, expressed in a common abstract unit.
 * Values are intentionally supplied by an economic adapter/system, not inferred
 * from raw stack counts. Unknown goods use a conservative unit value of 1.
 */
public final class ResourcePriceBook {
    private final Map<ResourceId, Double> prices = new LinkedHashMap<>();
    private final double defaultPrice;

    public ResourcePriceBook() {
        this(1.0);
    }

    public ResourcePriceBook(double defaultPrice) {
        this.defaultPrice = requirePrice(defaultPrice);
    }

    public void setPrice(ResourceId resource, double value) {
        prices.put(Objects.requireNonNull(resource, "resource"), requirePrice(value));
    }

    public double priceOf(ResourceId resource) {
        return prices.getOrDefault(Objects.requireNonNull(resource, "resource"), defaultPrice);
    }

    public double valueOf(ResourceBundle bundle) {
        Objects.requireNonNull(bundle, "bundle");
        double total = 0.0;
        for (Map.Entry<ResourceId, Long> entry : bundle.amounts().entrySet()) {
            total += priceOf(entry.getKey()) * entry.getValue();
        }
        return total;
    }

    private static double requirePrice(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException("Resource price must be finite and positive");
        }
        return value;
    }
}
