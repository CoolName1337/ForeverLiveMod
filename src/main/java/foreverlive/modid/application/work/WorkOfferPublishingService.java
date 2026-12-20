package foreverlive.modid.application.work;

import foreverlive.modid.domain.action.ActionType;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import foreverlive.modid.domain.economy.work.WorkOffer;
import foreverlive.modid.domain.economy.work.WorkOfferBoard;
import foreverlive.modid.domain.economy.work.WorkOfferId;
import foreverlive.modid.domain.economy.work.WorkProject;
import foreverlive.modid.domain.shared.ActorId;

import java.util.Objects;
import java.util.Optional;

/**
 * Lets an owner voluntarily turn a personal or shared objective into funded offers.
 * It never reserves or spends the reward at publication time; the reward is escrowed
 * atomically only when a worker accepts the offer.
 */
public final class WorkOfferPublishingService {
    private final WorkOfferBoard market;

    public WorkOfferPublishingService(WorkOfferBoard market) {
        this.market = Objects.requireNonNull(market, "market");
    }

    /**
     * Publish a repeatable resource-procurement job for a project. Each worker
     * delivers unitsPerWorker; workerSlots bounds the total number of contracts.
     */
    public Optional<WorkOffer> postProjectResourceOffer(
            ActorId issuer,
            WorkProject project,
            ResourceStore issuerResources,
            ActionType task,
            ResourceId output,
            long unitsPerWorker,
            ResourceBundle reward,
            String title,
            String description,
            long now,
            long expiresAt,
            int workerSlots
    ) {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(output, "output");
        if (!project.founderId().equals(Objects.requireNonNull(issuer, "issuer"))) {
            throw new IllegalArgumentException("Only the project founder may publish its procurement offer");
        }
        if (project.status() != WorkProject.Status.OPEN) return Optional.empty();
        boolean supportedOutput = (ActionType.WOODCUT.equals(task)
                        && (output.value().endsWith("_log") || output.value().endsWith("_stem")))
                || (ActionType.GATHER_BERRIES.equals(task)
                        && output.value().equals("minecraft:sweet_berries"));
        if (!supportedOutput) {
            throw new IllegalArgumentException("The selected action cannot produce the requested resource");
        }
        if (unitsPerWorker <= 0L || workerSlots < 1 || workerSlots > 64) {
            throw new IllegalArgumentException("Output quantity and worker capacity must be positive");
        }
        long totalRequired = Math.multiplyExact(unitsPerWorker, workerSlots);
        if (project.remaining(output) < totalRequired) return Optional.empty();
        ResourceBundle totalReward = multiply(Objects.requireNonNull(reward, "reward"), workerSlots);
        if (!issuerResources.snapshot().contains(totalReward)) return Optional.empty();

        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, task.value(), title, description,
                ResourceBundle.empty(), ResourceBundle.of(java.util.Map.of(output, unitsPerWorker)),
                reward, now, expiresAt, project.id(), workerSlots);
        market.post(offer, now);
        return Optional.of(offer);
    }

    private static ResourceBundle multiply(ResourceBundle bundle, int multiplier) {
        if (bundle.isEmpty()) return ResourceBundle.empty();
        java.util.Map<ResourceId, Long> amounts = new java.util.LinkedHashMap<>();
        bundle.amounts().forEach((id, amount) -> amounts.put(id, Math.multiplyExact(amount, multiplier)));
        return ResourceBundle.of(amounts);
    }
    /** Publish a privately funded construction job; the worker supplies its listed materials. */
    public Optional<WorkOffer> postConstructionOffer(
            ActorId issuer,
            ResourceStore issuerResources,
            ActionType constructionAction,
            ResourceBundle workerMaterials,
            ResourceBundle reward,
            String title,
            String description,
            long now,
            long expiresAt
    ) {
        Objects.requireNonNull(constructionAction, "constructionAction");
        if (!ActionType.BUILD_SHELTER.equals(constructionAction)
                && !ActionType.BUILD_CAMPFIRE.equals(constructionAction)) {
            throw new IllegalArgumentException("Only supported construction actions may be published here");
        }
        if (!issuerResources.snapshot().contains(Objects.requireNonNull(reward, "reward"))) {
            return Optional.empty();
        }
        WorkOffer offer = new WorkOffer(WorkOfferId.random(), issuer, constructionAction.value(),
                title, description, Objects.requireNonNull(workerMaterials, "workerMaterials"),
                ResourceBundle.empty(), reward, now, expiresAt, null, 1);
        market.post(offer, now);
        return Optional.of(offer);
    }
}
