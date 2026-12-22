package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.LinkedHashSet;

/**
 * Domain registry for offers and accepted contracts.
 *
 * <p>The board does not assign work. Agents decide whether an offer is worth
 * accepting; the board only enforces expiry and finite worker capacity.</p>
 */
public final class WorkOfferBoard {
    private final Map<WorkOfferId, WorkOffer> openOffers = new LinkedHashMap<>();
    private final Map<WorkContractId, WorkContract> contracts = new LinkedHashMap<>();

    public void post(WorkOffer offer, long now) {
        Objects.requireNonNull(offer, "offer");
        if (offer.isExpired(now)) throw new IllegalArgumentException("Cannot post an expired offer");
        if (openOffers.containsKey(offer.id())
                || contracts.values().stream().anyMatch(c -> c.offer().id().equals(offer.id()))) {
            throw new IllegalArgumentException("Offer id has already been used");
        }
        openOffers.put(offer.id(), offer);
    }

    public Optional<WorkContract> tryAccept(WorkOfferId offerId, ActorId workerId, long now) {
        Objects.requireNonNull(offerId, "offerId");
        Objects.requireNonNull(workerId, "workerId");
        WorkOffer offer = openOffers.get(offerId);
        if (offer == null) return Optional.empty();
        if (offer.isExpired(now)) {
            openOffers.remove(offerId);
            return Optional.empty();
        }
        if (offer.issuerId().equals(workerId) || remainingSlots(offerId) <= 0) return Optional.empty();

        WorkContract contract = new WorkContract(WorkContractId.random(), offer, workerId, now);
        contracts.put(contract.id(), contract);
        if (remainingSlots(offerId) <= 0) openOffers.remove(offerId);
        return Optional.of(contract);
    }

    /** Number of remaining acceptances; completed and failed contracts consume a slot. */
    public int remainingSlots(WorkOfferId offerId) {
        Objects.requireNonNull(offerId, "offerId");
        WorkOffer offer = openOffers.get(offerId);
        if (offer == null) {
            offer = contracts.values().stream()
                    .filter(contract -> contract.offer().id().equals(offerId))
                    .map(WorkContract::offer)
                    .findFirst().orElse(null);
        }
        if (offer == null) return 0;
        long accepted = contracts.values().stream()
                .filter(contract -> contract.offer().id().equals(offerId))
                .count();
        return (int) Math.max(0L, offer.workerSlots() - accepted);
    }

    /** Withdraw every still-open procurement offer for a completed/cancelled project. */
    public int withdrawProjectOffers(WorkProjectId projectId, ActorId issuerId) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(issuerId, "issuerId");
        int before = openOffers.size();
        openOffers.values().removeIf(offer -> projectId.equals(offer.projectId())
                && issuerId.equals(offer.issuerId()));
        return before - openOffers.size();
    }
    public boolean withdraw(WorkOfferId offerId, ActorId issuerId) {
        Objects.requireNonNull(offerId, "offerId");
        Objects.requireNonNull(issuerId, "issuerId");
        WorkOffer offer = openOffers.get(offerId);
        if (offer == null || !offer.issuerId().equals(issuerId)) return false;
        openOffers.remove(offerId);
        return true;
    }

    public List<WorkOffer> openOffers(long now) {
        expireOffers(now);
        return openOffers.values().stream()
                .filter(offer -> remainingSlots(offer.id()) > 0)
                .toList();
    }

    /** All offers referenced by the open market or retained contract history. */
    public Collection<WorkOffer> allOffers() {
        Map<WorkOfferId, WorkOffer> result = new LinkedHashMap<>(openOffers);
        contracts.values().forEach(contract -> result.putIfAbsent(contract.offer().id(), contract.offer()));
        return List.copyOf(result.values());
    }

    /** Snapshot of which offer IDs are currently visible on the market. */
    public Set<WorkOfferId> openOfferIds() {
        return Set.copyOf(new LinkedHashSet<>(openOffers.keySet()));
    }

    /**
     * Restore a validated world snapshot. This is persistence hydration, not a
     * gameplay operation: it must not create new contracts or consume resources.
     */
    public void restoreSnapshot(
            Collection<WorkOffer> offers,
            Collection<WorkContract> restoredContracts,
            Set<WorkOfferId> openIds
    ) {
        Objects.requireNonNull(offers, "offers");
        Objects.requireNonNull(restoredContracts, "restoredContracts");
        Objects.requireNonNull(openIds, "openIds");
        Map<WorkOfferId, WorkOffer> byId = new LinkedHashMap<>();
        for (WorkOffer offer : offers) {
            if (byId.putIfAbsent(offer.id(), offer) != null) {
                throw new IllegalArgumentException("Duplicate persisted offer id");
            }
        }
        Map<WorkContractId, WorkContract> contractMap = new LinkedHashMap<>();
        for (WorkContract contract : restoredContracts) {
            if (contractMap.putIfAbsent(contract.id(), contract) != null) {
                throw new IllegalArgumentException("Duplicate persisted contract id");
            }
            WorkOffer storedOffer = byId.get(contract.offer().id());
            if (storedOffer == null || !storedOffer.equals(contract.offer())) {
                throw new IllegalArgumentException("Persisted contract references an unknown offer");
            }
        }
        for (WorkOfferId id : openIds) {
            if (!byId.containsKey(id)) throw new IllegalArgumentException("Open market references an unknown offer");
            if (contractMap.values().stream().filter(contract -> contract.offer().id().equals(id)).count()
                    >= byId.get(id).workerSlots()) {
                throw new IllegalArgumentException("Persisted offer has no remaining worker capacity");
            }
        }
        openOffers.clear();
        contracts.clear();
        openIds.forEach(id -> openOffers.put(id, byId.get(id)));
        contracts.putAll(contractMap);
    }

    public Collection<WorkContract> contracts() {
        return List.copyOf(contracts.values());
    }

    public Optional<WorkContract> findContract(WorkContractId id) {
        return Optional.ofNullable(contracts.get(Objects.requireNonNull(id, "id")));
    }

    public List<WorkContract> contractsFor(ActorId actorId) {
        Objects.requireNonNull(actorId, "actorId");
        List<WorkContract> result = new ArrayList<>();
        for (WorkContract contract : contracts.values()) {
            if (contract.workerId().equals(actorId) || contract.issuerId().equals(actorId)) {
                result.add(contract);
            }
        }
        return List.copyOf(result);
    }

    public int expireOffers(long now) {
        int before = openOffers.size();
        openOffers.values().removeIf(offer -> offer.isExpired(now)
                || remainingSlots(offer.id()) <= 0);
        return before - openOffers.size();
    }
}
