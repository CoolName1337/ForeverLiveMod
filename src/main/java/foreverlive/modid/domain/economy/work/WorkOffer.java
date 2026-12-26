package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;
import java.util.Optional;

/**
 * An open proposal for a concrete piece of work.
 *
 * <p>A project is the shared outcome; this offer is one repeatable labour
 * opportunity contributing to it. The offer describes an exchange, not its
 * Minecraft execution. Multiple workers may accept it up to workerSlots.</p>
 */
public record WorkOffer(
        WorkOfferId id,
        ActorId issuerId,
        String taskType,
        String title,
        String description,
        ResourceBundle requiredMaterials,
        ResourceBundle expectedOutput,
        ResourceBundle reward,
        long createdAt,
        long expiresAt,
        WorkProjectId projectId,
        int workerSlots
) {
    /** Original single-worker constructor. */
    public WorkOffer(
            WorkOfferId id, ActorId issuerId, String taskType, String title, String description,
            ResourceBundle requiredMaterials, ResourceBundle reward, long createdAt, long expiresAt
    ) {
        this(id, issuerId, taskType, title, description, requiredMaterials, ResourceBundle.empty(),
                reward, createdAt, expiresAt, null, 1);
    }

    /** Multi-worker/project constructor retained for existing callers. */
    public WorkOffer(
            WorkOfferId id, ActorId issuerId, String taskType, String title, String description,
            ResourceBundle requiredMaterials, ResourceBundle reward, long createdAt, long expiresAt,
            WorkProjectId projectId, int workerSlots
    ) {
        this(id, issuerId, taskType, title, description, requiredMaterials, ResourceBundle.empty(),
                reward, createdAt, expiresAt, projectId, workerSlots);
    }

    public WorkOffer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(issuerId, "issuerId");
        taskType = requireText(taskType, "taskType");
        title = requireText(title, "title");
        description = Objects.requireNonNull(description, "description").trim();
        Objects.requireNonNull(requiredMaterials, "requiredMaterials");
        Objects.requireNonNull(expectedOutput, "expectedOutput");
        Objects.requireNonNull(reward, "reward");
        if (createdAt < 0L) throw new IllegalArgumentException("createdAt must not be negative");
        if (expiresAt <= createdAt) throw new IllegalArgumentException("expiresAt must be after createdAt");
        if (reward.isEmpty()) throw new IllegalArgumentException("A work offer must provide a reward");
        if (projectId != null && expectedOutput.isEmpty()) {
            throw new IllegalArgumentException("A project-linked offer must define measurable deliverables");
        }
        if (workerSlots < 1 || workerSlots > 64) {
            throw new IllegalArgumentException("workerSlots must be between 1 and 64");
        }
    }

    public Optional<WorkProjectId> project() {
        return Optional.ofNullable(projectId);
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
