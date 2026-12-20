package foreverlive.modid.domain.employment;

import foreverlive.modid.domain.shared.ActorId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Bounded domain aggregate for published work opportunities and accepted agreements. */
public final class WorkOfferBoard {
    public static final int MAX_PUBLISHED_OFFERS = 1024;
    private final Map<WorkOfferId, WorkOffer> offers = new LinkedHashMap<>();
    private final Map<EmploymentContractId, EmploymentContract> contracts = new LinkedHashMap<>();
    private final Map<ActorId, EmploymentContractId> activeContractByEmployee = new LinkedHashMap<>();
    private final Map<WorkOfferId, EmploymentContractId> acceptedOfferContracts = new LinkedHashMap<>();

    public boolean publish(WorkOffer offer) {
        Objects.requireNonNull(offer, "offer");
        if (offers.containsKey(offer.id()) || offers.size() >= MAX_PUBLISHED_OFFERS) return false;
        offers.put(offer.id(), offer);
        return true;
    }

    public Optional<WorkOffer> findOffer(WorkOfferId id) {
        return Optional.ofNullable(offers.get(Objects.requireNonNull(id, "id")));
    }

    /** Returns a bounded immutable view and stops once the caller's budget is met. */
    public List<WorkOffer> availableTo(ActorId agent, long now, int limit) {
        Objects.requireNonNull(agent, "agent");
        if (limit <= 0 || offers.isEmpty()) return List.of();
        List<WorkOffer> result = new ArrayList<>(Math.min(limit, 16));
        for (WorkOffer offer : offers.values()) {
            if (!acceptedOfferContracts.containsKey(offer.id()) && offer.canBeAcceptedBy(agent, now)) {
                result.add(offer);
                if (result.size() >= limit) break;
            }
        }
        return List.copyOf(result);
    }

    /** Stable snapshot for persistence adapters. */
    public List<WorkOffer> offers() { return List.copyOf(offers.values()); }

    /** An offer can be accepted once; an agent can hold one active contract in this initial model. */
    public Optional<EmploymentContract> accept(WorkOfferId offerId, ActorId employee, long now) {
        Objects.requireNonNull(offerId, "offerId");
        Objects.requireNonNull(employee, "employee");
        WorkOffer offer = offers.get(offerId);
        if (offer == null || acceptedOfferContracts.containsKey(offerId)
                || activeContractByEmployee.containsKey(employee)
                || !offer.canBeAcceptedBy(employee, now)) return Optional.empty();
        EmploymentContract contract = EmploymentContract.fromAcceptedOffer(offer, employee, now);
        contracts.put(contract.id(), contract);
        activeContractByEmployee.put(employee, contract.id());
        acceptedOfferContracts.put(offerId, contract.id());
        return Optional.of(contract);
    }

    public Optional<EmploymentContract> findActiveContract(ActorId employee) {
        Objects.requireNonNull(employee, "employee");
        EmploymentContractId id = activeContractByEmployee.get(employee);
        return id == null ? Optional.empty() : Optional.ofNullable(contracts.get(id));
    }

    public Optional<EmploymentContract> findContract(EmploymentContractId id) {
        return Optional.ofNullable(contracts.get(Objects.requireNonNull(id, "id")));
    }

    public Optional<EmploymentContract> complete(EmploymentContractId id, long now) {
        return close(id, now, true);
    }

    public Optional<EmploymentContract> terminate(EmploymentContractId id, long now) {
        return close(id, now, false);
    }

    private Optional<EmploymentContract> close(EmploymentContractId id, long now, boolean completed) {
        Objects.requireNonNull(id, "id");
        EmploymentContract current = contracts.get(id);
        if (current == null || current.status() != EmploymentContract.Status.ACTIVE) return Optional.empty();
        EmploymentContract closed = completed ? current.complete(now) : current.terminate(now);
        contracts.put(id, closed);
        activeContractByEmployee.remove(closed.employee(), id);
        return Optional.of(closed);
    }

    public List<EmploymentContract> contracts() { return List.copyOf(contracts.values()); }

    public int openOfferCount(long now) {
        int count = 0;
        for (WorkOffer offer : offers.values()) {
            if (offer.isOpenAt(now) && !acceptedOfferContracts.containsKey(offer.id())) count++;
        }
        return count;
    }
}
