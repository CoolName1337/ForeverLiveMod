package foreverlive.modid.domain.economy.work;

import foreverlive.modid.domain.shared.ActorId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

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
