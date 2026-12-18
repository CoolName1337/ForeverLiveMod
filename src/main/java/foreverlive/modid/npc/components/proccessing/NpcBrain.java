package foreverlive.modid.npc.components.proccessing;

import foreverlive.modid.npc.SyncCategory;
import foreverlive.modid.domain.agent.GoalIntent;
import foreverlive.modid.domain.agent.GoalSelectionPolicy;
import foreverlive.modid.npc.BrainController;
import foreverlive.modid.npc.data.behaviors.Behavior;
import foreverlive.modid.entities.NpcEntity;
import foreverlive.modid.npc.logic.BehaviorRegistry;
import foreverlive.modid.npc.data.motivations.MotivationSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

public class NpcBrain {
    private final Map<NeedType, MotivationSource> motivations = new EnumMap<>(NeedType.class);
    private final NpcEntity npc;
    private NeedType currentActiveGoal;
    private Behavior activeBehavior;
    private float lastGoalScore = 0f;

    public void setCurrentGoal(NeedType goal) {
        this.currentActiveGoal = goal;
        if (goal == null) npc.agentState().setActiveGoal(null);
        else npc.agentState().setActiveGoal(new GoalIntent(goal.getKey(), lastGoalScore, npc.level().getGameTime()));
    }

    public NeedType getCurrentGoal() {
        return this.currentActiveGoal;
    }

    public NpcBrain(NpcEntity npc) {
        this.npc = npc;
        setupMotivations();
        this.currentActiveGoal = NeedType.IDLE;
    }

    public void save(ValueOutput out) {
        if (currentActiveGoal != null) {
            out.putString("current_goal", currentActiveGoal.name());
        }
        out.putFloat("last_goal_score", lastGoalScore);
    }

    public void load(ValueInput in) {
        if (in.contains("current_goal")) {
            try {
                this.currentActiveGoal = NeedType.valueOf(in.getStringOr("current_goal", "IDLE"));
            } catch (IllegalArgumentException e) {
                this.currentActiveGoal = NeedType.IDLE;
            }
        }
        this.lastGoalScore = in.getFloatOr("last_goal_score", 0);
        if (currentActiveGoal != null) {
            npc.agentState().setActiveGoal(new GoalIntent(currentActiveGoal.getKey(), lastGoalScore, npc.level().getGameTime()));
        }
    }

    public void tick() {
        // The server owns decisions and behavior side effects. Clients only render synchronized state.
        if (npc.level().isClientSide()) return;

        updateActiveBehavior();

        if (BrainController.isPhase(this.npc, 5)) return;
        think();
    }
    public void reThink(){
        if (npc.level().isClientSide()) return;
        stopActiveBehavior();
        think();
    }
    public void think() {
        if (npc.level().isClientSide()) return;
        // Обновляем скор текущей задачи, чтобы понимать, пора ли её бросить
        if (currentActiveGoal != null) {
            MotivationSource currentSource = motivations.get(currentActiveGoal);
            if (currentSource != null) {
                this.lastGoalScore = currentSource.getScore(npc);
            }
        }

        NeedType winner = null;
        float maxScore = -1.0f;

        // Опрашиваем всех провайдеров мотивации
        for (var entry : motivations.entrySet()) {
            float currentScore = entry.getValue().getScore(npc);
            if (currentScore > maxScore) {
                maxScore = currentScore;
                winner = entry.getKey();
            }
        }

        if (winner == null || maxScore <= 0) return;

        // Если победил тот же, кто и был — ничего не меняем
        if (winner == currentActiveGoal) return;

        // Порог переключения (hysteresis), чтобы Григорий не метался
        boolean isFree = currentActiveGoal == null || currentActiveGoal == NeedType.IDLE;
        if (GoalSelectionPolicy.shouldReplace(maxScore, lastGoalScore, isFree)) {
            startBehavior(winner, maxScore);
        }
    }

    private void startBehavior(NeedType type, float score) {
        // Detach the previous instance before calling user code; callbacks may re-enter the brain.
        Behavior previous = activeBehavior;
        activeBehavior = null;
        if (previous != null) previous.onStop(npc);

        Behavior next = BehaviorRegistry.create(type);
        if (next == null && type != NeedType.IDLE) {
            type = NeedType.IDLE;
            next = BehaviorRegistry.create(type);
        }

        currentActiveGoal = type;
        lastGoalScore = score;
        npc.agentState().setActiveGoal(new GoalIntent(type.getKey(), score, npc.level().getGameTime()));
        activeBehavior = next;

        if (next != null) {
            next.onStart(npc);
        }

        npc.syncTracker.markDirty(SyncCategory.GOAL);
    }

    private void updateActiveBehavior() {
        if (activeBehavior == null) {
            // A loaded goal is restored lazily so its runtime state is always fresh.
            activeBehavior = BehaviorRegistry.create(currentActiveGoal);
            if (activeBehavior != null) activeBehavior.onStart(npc);
        }

        Behavior behavior = activeBehavior;
        if (behavior == null) {
            currentActiveGoal = NeedType.IDLE;
            npc.agentState().setActiveGoal(new GoalIntent(NeedType.IDLE.getKey(), 0.0f, npc.level().getGameTime()));
            return;
        }

        behavior.onUpdate(npc);

        // A behavior may stop or replace itself from inside a callback.
        if (behavior != activeBehavior) return;

        if (behavior.isFinished(npc) && currentActiveGoal != NeedType.IDLE) {
            startBehavior(NeedType.IDLE, 5.0f);
        }
    }

    public void stopActiveBehavior() {
        Behavior previous = activeBehavior;
        activeBehavior = null;
        currentActiveGoal = NeedType.IDLE;
        npc.agentState().setActiveGoal(new GoalIntent(NeedType.IDLE.getKey(), 0.0f, npc.level().getGameTime()));
        if (previous != null) previous.onStop(npc);
    }
    private void setupMotivations() {
        // Простые нужды (Голод, Жажда)
        for (NeedType type : Arrays.asList(NeedType.HUNGER, NeedType.THIRST)) {
            motivations.put(type, entity -> {
                float deficit = 100 - entity.getNeedValue(type);
                return deficit >= entity.getNeedThreshold(type) ? deficit : 0;
            });
        }

        motivations.put(NeedType.SLEEP, entity -> {
            float val = entity.getNeedValue(NeedType.SLEEP);
            float deficit = 100 - val;
            long time = entity.level().getGameTime() % 24000;
            boolean isNight = time > 13000 && time < 23000;
            boolean isAlreadySleeping = entity.brain.getCurrentGoal() == NeedType.SLEEP;

            // Если он УЖЕ спит, даем огромный приоритет, чтобы досмотрел сон до 100%
            if (isAlreadySleeping) {
                return val < 95 ? 80.0f : 0.0f;
            }

            // Если он не спит:
            float score = deficit;
            if (isNight) {
                // Ночью идем спать, только если устали хотя бы на 30%
                score = (deficit > 30) ? score + 40 : 0;
            } else {
                // Днем - только если валимся с ног
                score -= 50.0f;
            }

            return Math.max(0, score);
        });

        motivations.put(NeedType.IDLE, entity -> 5.0f); // Базовый шум

        motivations.put(NeedType.SAFETY, entity -> {
            var hostiles = npc.memory.nearestEntities.stream()
                    .filter(e -> e instanceof Monster && e.isAlive())
                    .toList();

            if (hostiles.isEmpty()) return 0.0f;

            // Расчет агрессии: чем ближе враг и чем их больше, тем выше Utility
            float threatLevel = 0;
            for (Entity m : hostiles) {
                double dist = npc.distanceToSqr(m);
                threatLevel += (dist < 16) ? 40 : 20; // В упор — страшно
            }

            // Если нас уже бьют, Utility взлетает до небес
            if (npc.getLastHurtByMob() != null && npc.getLastHurtByMob().isAlive()) {
                threatLevel += 50;
            }
            return Math.min(threatLevel, 150.0f);
        });
    }
}
