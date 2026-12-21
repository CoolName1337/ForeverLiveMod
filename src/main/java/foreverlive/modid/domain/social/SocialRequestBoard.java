package foreverlive.modid.domain.social;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** World-owned request registry; existence here does not imply that any NPC knows about a request. */
public final class SocialRequestBoard {
    private static final int MAX_REQUESTS = 2_048;
    private final LinkedHashMap<String, SocialRequest> requests = new LinkedHashMap<>();
    private final LinkedHashMap<String, java.util.LinkedHashSet<ActorId>> knownBy = new LinkedHashMap<>();

    public SocialRequest publish(SocialRequest request, long now) {
        Objects.requireNonNull(request, "request");
        expireAt(now);
        Optional<SocialRequest> existing = requests.values().stream()
                .filter(candidate -> candidate.authorId().equals(request.authorId())
                        && candidate.kind() == request.kind() && candidate.status() == SocialRequest.Status.OPEN)
                .findFirst();
        if (existing.isPresent()) return existing.get();
        if (requests.size() >= MAX_REQUESTS) pruneTerminal();
        if (requests.size() >= MAX_REQUESTS) throw new IllegalStateException("Social request board is full");
        requests.put(request.id(), request);
        knownBy.computeIfAbsent(request.id(), ignored -> new java.util.LinkedHashSet<>()).add(request.authorId());
        return request;
    }

    /** Returns requests authored by one participant; callers must already have observed a real encounter. */
    public List<SocialRequest> openBetween(ActorId author, ActorId listener, long now) {
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(listener, "listener");
        expireAt(now);
        return requests.values().stream()
                .filter(request -> request.authorId().equals(author) && !author.equals(listener)
                        && request.isOpenAt(now) && isKnownBy(request.id(), listener))
                .toList();
    }

    /** A request is disclosed only by its author or by an actor who already knows it. */
    public boolean disclose(String requestId, ActorId listener, ActorId source, long now) {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(listener, "listener");
        Objects.requireNonNull(source, "source");
        expireAt(now);
        SocialRequest request = requests.get(requestId);
        if (request == null || !request.isOpenAt(now) || listener.equals(request.authorId())) return false;
        var known = knownBy.computeIfAbsent(requestId, ignored -> new java.util.LinkedHashSet<>());
        if (!source.equals(request.authorId()) && !known.contains(source)) return false;
        return known.add(listener);
    }

    public boolean isKnownBy(String requestId, ActorId actor) {
        return knownBy.getOrDefault(requestId, new java.util.LinkedHashSet<>()).contains(actor);
    }

    public List<Knowledge> knowledgeSnapshot() {
        List<Knowledge> snapshot = new ArrayList<>();
        knownBy.forEach((requestId, actors) -> actors.forEach(actor -> snapshot.add(new Knowledge(requestId, actor))));
        return List.copyOf(snapshot);
    }

    public void restoreKnowledge(List<Knowledge> snapshot) {
        knownBy.clear();
        if (snapshot != null) for (Knowledge knowledge : snapshot) {
            if (knowledge != null && requests.containsKey(knowledge.requestId())) {
                knownBy.computeIfAbsent(knowledge.requestId(), ignored -> new java.util.LinkedHashSet<>())
                        .add(knowledge.actorId());
            }
        }
        requests.values().forEach(request ->
                knownBy.computeIfAbsent(request.id(), ignored -> new java.util.LinkedHashSet<>()).add(request.authorId()));
    }

    public record Knowledge(String requestId, ActorId actorId) {
        public Knowledge { Objects.requireNonNull(requestId); Objects.requireNonNull(actorId); }
    }

    public Optional<SocialRequest> find(String id) {
        return Optional.ofNullable(requests.get(Objects.requireNonNull(id, "id")));
    }

    public SocialRequest update(SocialRequest request) {
        Objects.requireNonNull(request, "request");
        if (!requests.containsKey(request.id())) throw new IllegalArgumentException("Unknown social request");
        requests.put(request.id(), request);
        return request;
    }

    public void expireAt(long now) {
        for (var entry : new ArrayList<>(requests.entrySet())) {
            SocialRequest expired = entry.getValue().expire(now);
            if (expired != entry.getValue()) requests.put(entry.getKey(), expired);
        }
    }

    public List<SocialRequest> all() { return List.copyOf(requests.values()); }

    public void restore(List<SocialRequest> snapshot) {
        requests.clear();
        knownBy.clear();
        if (snapshot == null) return;
        snapshot.stream().filter(Objects::nonNull)
                .sorted(java.util.Comparator.comparingLong(SocialRequest::createdAt))
                .skip(Math.max(0, snapshot.size() - MAX_REQUESTS))
                .forEach(request -> {
                    requests.put(request.id(), request);
                    knownBy.computeIfAbsent(request.id(), ignored -> new java.util.LinkedHashSet<>()).add(request.authorId());
                });
    }

    private void pruneTerminal() {
        requests.entrySet().removeIf(entry -> {
            boolean remove = entry.getValue().status() != SocialRequest.Status.OPEN
                    && entry.getValue().status() != SocialRequest.Status.ACCEPTED;
            if (remove) knownBy.remove(entry.getKey());
            return remove;
        });
    }
}
