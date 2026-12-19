package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/**
 * An open proposal for a concrete piece of work.
 *
 * <p>The offer describes the exchange, not how the task is performed.
 * Minecraft-specific targets and navigation stay in an execution adapter.</p>
 */
public record WorkOffer(
        WorkOfferId id,
        ActorId issuerId,
        String taskType,
        String title,
        String description,
        ResourceBundle requiredMaterials,
        ResourceBundle reward,
        long createdAt,
        long expiresAt
) {
    public WorkOffer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(issuerId, "issuerId");
        taskType = requireText(taskType, "taskType");
        title = requireText(title, "title");
        description = Objects.requireNonNull(description, "description").trim();
        Objects.requireNonNull(requiredMaterials, "requiredMaterials");
        Objects.requireNonNull(reward, "reward");
        if (createdAt < 0L) throw new IllegalArgumentException("createdAt must not be negative");
        if (expiresAt <= createdAt) throw new IllegalArgumentException("expiresAt must be after createdAt");
        if (reward.isEmpty()) throw new IllegalArgumentException("A work offer must provide a reward");
    }

    public boolean isExpired(long now) {
        return now >= expiresAt;
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank");
        return normalized;
    }
}
