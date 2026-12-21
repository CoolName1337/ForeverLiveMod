package foreverlive.modid.domain.social;

import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;

/** A bounded, time-limited request that becomes known only through an explicit social encounter. */
public record SocialRequest(
        String id,
        ActorId authorId,
        Kind kind,
        ResourceId resourceId,
        long amount,
        long createdAt,
        long expiresAt,
        Status status,
        ActorId responderId,
        long resolvedAt
) {
    public enum Kind { FOOD }
    public enum Status { OPEN, ACCEPTED, DELIVERED, DECLINED, EXPIRED }

    public SocialRequest {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(authorId, "authorId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(status, "status");
        if (id.isBlank() || amount <= 0L || createdAt < 0L || expiresAt <= createdAt || resolvedAt < 0L) {
            throw new IllegalArgumentException("Invalid social request bounds");
        }
        if ((status == Status.ACCEPTED || status == Status.DELIVERED || status == Status.DECLINED)
                && responderId == null) {
            throw new IllegalArgumentException("Resolved requests require a responder");
        }
    }

    public static SocialRequest food(ActorId author, ResourceId resource, long now, long expiresAt) {
        return food(author, resource, 1L, now, expiresAt);
    }

    /** Creates a food request for an explicit quantity; physical delivery remains an application concern. */
    public static SocialRequest food(ActorId author, ResourceId resource, long amount, long now, long expiresAt) {
        return new SocialRequest(java.util.UUID.randomUUID().toString(), author, Kind.FOOD,
                resource, amount, now, expiresAt, Status.OPEN, null, 0L);
    }

    public boolean isOpenAt(long now) {
        return status == Status.OPEN && now < expiresAt;
    }

    public SocialRequest accept(ActorId responder, long now) {
        requireOpen(now);
        return new SocialRequest(id, authorId, kind, resourceId, amount, createdAt, expiresAt,
                Status.ACCEPTED, Objects.requireNonNull(responder), now);
    }

    public SocialRequest deliver(long now) {
        if (status != Status.ACCEPTED) throw new IllegalStateException("Only accepted requests can be delivered");
        return new SocialRequest(id, authorId, kind, resourceId, amount, createdAt, expiresAt,
                Status.DELIVERED, responderId, now);
    }

    public SocialRequest decline(ActorId responder, long now) {
        requireOpen(now);
        return new SocialRequest(id, authorId, kind, resourceId, amount, createdAt, expiresAt,
                Status.DECLINED, Objects.requireNonNull(responder), now);
    }

    /** Closes an accepted request when physical delivery cannot be completed. */
    public SocialRequest reopenAfterFailedDelivery(long now) {
        if (status != Status.ACCEPTED) throw new IllegalStateException("Only accepted requests can be reopened");
        if (now >= expiresAt) return expire(expiresAt);
        return new SocialRequest(id, authorId, kind, resourceId, amount, createdAt, expiresAt,
                Status.OPEN, null, 0L);
    }

    public SocialRequest expire(long now) {
        if (status != Status.OPEN || now < expiresAt) return this;
        return new SocialRequest(id, authorId, kind, resourceId, amount, createdAt, expiresAt,
                Status.EXPIRED, null, now);
    }

    private void requireOpen(long now) {
        if (!isOpenAt(now)) throw new IllegalStateException("Social request is no longer open");
    }
}
