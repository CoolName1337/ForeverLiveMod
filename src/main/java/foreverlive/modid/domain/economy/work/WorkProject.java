package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A persistent shared objective composed of independently offered pieces of work.
 *
 * <p>A project is an outcome ("prepare a shelter"), not an executable action.
 * It owns progress accounting only; offers, contracts, motivation, ownership,
 * and Minecraft execution remain separate concerns.</p>
 */
public final class WorkProject {
    public enum Status { OPEN, COMPLETED, CANCELLED }

    private final WorkProjectId id;
    private final ActorId founderId;
    private final String title;
    private final String description;
    private final ResourceBundle target;
    private final Map<ResourceId, Long> delivered = new LinkedHashMap<>();
    private final Map<ActorId, ResourceBundle> contributions = new LinkedHashMap<>();
    private final long createdAt;
    private Status status = Status.OPEN;
    private long finishedAt = -1L;

    public WorkProject(
            WorkProjectId id,
            ActorId founderId,
            String title,
            String description,
            ResourceBundle target,
            long createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.founderId = Objects.requireNonNull(founderId, "founderId");
        this.title = requireText(title, "title");
        this.description = Objects.requireNonNull(description, "description").trim();
        this.target = Objects.requireNonNull(target, "target");
        if (target.isEmpty()) throw new IllegalArgumentException("A project must have a measurable target");
        if (createdAt < 0L) throw new IllegalArgumentException("createdAt must not be negative");
        this.createdAt = createdAt;
    }

    public WorkProjectId id() { return id; }
    public ActorId founderId() { return founderId; }
    public String title() { return title; }
    public String description() { return description; }
    public ResourceBundle target() { return target; }
    public long createdAt() { return createdAt; }
    public Status status() { return status; }
    public long finishedAt() { return finishedAt; }
    public Map<ActorId, ResourceBundle> contributions() { return Map.copyOf(contributions); }
    public ResourceBundle deliveredBundle() {
        return delivered.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(delivered);
    }

    /** Rehydrates project progress without replaying delivery side effects. */
    public static WorkProject restore(
            WorkProjectId id, ActorId founderId, String title, String description,
            ResourceBundle target, long createdAt, ResourceBundle delivered,
            Map<ActorId, ResourceBundle> contributions, Status status, long finishedAt
    ) {
        WorkProject project = new WorkProject(id, founderId, title, description, target, createdAt);
        Objects.requireNonNull(delivered, "delivered").amounts().forEach((resource, amount) -> {
            if (amount > target.amountOf(resource)) {
                throw new IllegalArgumentException("Persisted project delivery exceeds its target");
            }
            project.delivered.put(resource, amount);
        });
        Objects.requireNonNull(contributions, "contributions").forEach((actor, goods) ->
                project.contributions.put(Objects.requireNonNull(actor, "contributor"),
                        Objects.requireNonNull(goods, "contribution")));
        project.status = Objects.requireNonNull(status, "status");
        project.finishedAt = finishedAt;
        if (status == Status.OPEN && (finishedAt != -1L || project.isComplete())) {
            throw new IllegalArgumentException("Open project has terminal progress");
        }
        if (status == Status.COMPLETED && (!project.isComplete() || finishedAt < createdAt)) {
            throw new IllegalArgumentException("Completed project has incomplete progress");
        }
        if (status == Status.CANCELLED && (finishedAt < createdAt || project.isComplete())) {
            throw new IllegalArgumentException("Cancelled project has invalid terminal state");
        }
        return project;
    }

    public long delivered(ResourceId resource) {
        return delivered.getOrDefault(Objects.requireNonNull(resource, "resource"), 0L);
    }

    public long remaining(ResourceId resource) {
        return Math.max(0L, target.amountOf(resource) - delivered(resource));
    }

    public boolean isComplete() {
        return target.amounts().keySet().stream().allMatch(resource -> remaining(resource) == 0L);
    }

    /** Record verified delivery, never merely promised or collected work. */
    public void recordDelivery(ActorId contributor, ResourceBundle goods, long now) {
        Objects.requireNonNull(contributor, "contributor");
        Objects.requireNonNull(goods, "goods");
        // Accepted contracts remain binding if the founder later closes the project.
        // Their deliveries are still paid for, but no longer alter closed-project progress.
        if (status != Status.OPEN) return;
        if (now < createdAt) throw new IllegalArgumentException("Time precedes project creation");
        if (goods.isEmpty()) throw new IllegalArgumentException("Delivery must contain resources");

        Map<ResourceId, Long> accepted = new LinkedHashMap<>();
        for (Map.Entry<ResourceId, Long> entry : goods.amounts().entrySet()) {
            long amount = Math.min(entry.getValue(), remaining(entry.getKey()));
            if (amount > 0L) {
                accepted.put(entry.getKey(), amount);
                delivered.merge(entry.getKey(), amount, Math::addExact);
            }
        }
        if (accepted.isEmpty()) return;

        ResourceBundle acceptedBundle = ResourceBundle.of(accepted);
        contributions.merge(contributor, acceptedBundle, ResourceBundle::plus);
        if (isComplete()) {
            status = Status.COMPLETED;
            finishedAt = now;
        }
    }

    public void cancel(ActorId actor, long now) {
        if (!founderId.equals(Objects.requireNonNull(actor, "actor"))) {
            throw new IllegalArgumentException("Only the project founder may cancel it");
        }
        ensureOpen(now);
        status = Status.CANCELLED;
        finishedAt = now;
    }

    private void ensureOpen(long now) {
        if (status != Status.OPEN) throw new IllegalStateException("Project is not open");
        if (now < createdAt) throw new IllegalArgumentException("Time precedes project creation");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " must not be blank");
        return normalized;
    }
}
