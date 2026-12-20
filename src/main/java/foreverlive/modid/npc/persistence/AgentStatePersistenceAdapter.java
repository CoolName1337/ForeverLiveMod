package foreverlive.modid.npc.persistence;

import foreverlive.modid.domain.agent.AgentPersonality;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.AttributeType;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.agent.PersonalityTrait;
import foreverlive.modid.domain.agent.SkillType;
import foreverlive.modid.domain.intent.Intent;
import foreverlive.modid.domain.intent.IntentId;
import foreverlive.modid.domain.intent.IntentStatus;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.npc.components.proccessing.NeedType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.List;

/** Minecraft persistence boundary for the domain-owned agent aggregate. */
public final class AgentStatePersistenceAdapter {
    private static final int MAX_INTENTS = 64;

    public void save(AgentState state, ValueOutput output) {
        output.putString("agent_id", state.id().toString());
        for (NeedType type : NeedType.values()) {
            NeedState need = state.getNeed(type.id());
            if (need != null && type.isPersistent()) output.putFloat(type.id().value(), need.getValue());
        }
        savePersonality(state.personality(), output);
        List<Intent> intents = state.intents().all().stream().limit(MAX_INTENTS).toList();
        output.putInt("intent_count", intents.size());
        for (int i = 0; i < intents.size(); i++) {
            Intent intent = intents.get(i);
            String key = "intent_" + i + "_";
            output.putString(key + "id", intent.id().toString());
            output.putString(key + "owner", intent.ownerId().toString());
            output.putString(key + "kind", intent.kind());
            output.putString(key + "outcome", intent.desiredOutcome());
            output.putString(key + "reason", intent.reason());
            output.putFloat(key + "motivation", intent.motivation());
            output.putLong(key + "created", intent.createdAt());
            output.putLong(key + "expires", intent.expiresAt());
            output.putString(key + "status", intent.status().name());
            output.putLong(key + "updated", intent.updatedAt());
        }
    }

    public void load(AgentState state, ValueInput input, NeedType[] availableNeeds) {
        String savedActorId = input.getStringOr("agent_id", "");
        if (!savedActorId.isBlank()) {
            try { state.restoreIdentity(ActorId.parse(savedActorId)); }
            catch (IllegalArgumentException ignored) { }
        }
        for (NeedType type : availableNeeds) {
            float value = type.isPersistent() ? input.getFloatOr(type.id().value(), 100.0f) : 100.0f;
            NeedState need = state.getNeed(type.id());
            if (need == null) state.configureNeed(type.id(),
                    new NeedState(1.0f, 40.0f, 1.0f, type.decaysOverTime(), value));
            else need.setValue(value);
        }
        loadPersonality(state.personality(), input);
        int count = Math.clamp(input.getIntOr("intent_count", 0), 0, MAX_INTENTS);
        List<Intent> restored = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String key = "intent_" + i + "_";
            try {
                ActorId owner = ActorId.parse(input.getStringOr(key + "owner", ""));
                if (!owner.equals(state.id())) continue;
                IntentStatus status = IntentStatus.valueOf(input.getStringOr(key + "status", ""));
                restored.add(new Intent(
                        IntentId.parse(input.getStringOr(key + "id", "")), owner,
                        input.getStringOr(key + "kind", ""),
                        input.getStringOr(key + "outcome", ""),
                        input.getStringOr(key + "reason", ""),
                        input.getFloatOr(key + "motivation", 0.0f),
                        input.getLongOr(key + "created", 0L),
                        input.getLongOr(key + "expires", 0L), status,
                        input.getLongOr(key + "updated", 0L)));
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // Skip one malformed entry without discarding valid agent state.
            }
        }
        try { state.intents().restore(restored); }
        catch (IllegalArgumentException ignored) { state.intents().restore(List.of()); }
    }

    private static void savePersonality(AgentPersonality personality, ValueOutput output) {
        output.putFloat("m", personality.getMood());
        long traitMask = 0L;
        for (PersonalityTrait trait : personality.getTraits()) traitMask |= 1L << trait.ordinal();
        output.putLong("t", traitMask);
        for (int i = 0; i < AttributeType.values().length; i++)
            output.putFloat("a_" + i, personality.getAttribute(AttributeType.values()[i]));
        for (int i = 0; i < SkillType.values().length; i++)
            output.putFloat("s_" + i, personality.getSkill(SkillType.values()[i]));
    }

    private static void loadPersonality(AgentPersonality personality, ValueInput input) {
        personality.setMood(input.getFloatOr("m", 50.0f));
        long traitMask = input.getLongOr("t", 0L);
        for (PersonalityTrait trait : PersonalityTrait.values())
            if ((traitMask & (1L << trait.ordinal())) != 0L) personality.addTrait(trait);
        for (int i = 0; i < AttributeType.values().length; i++)
            personality.setAttribute(AttributeType.values()[i], input.getFloatOr("a_" + i, 0.0f));
        for (int i = 0; i < SkillType.values().length; i++)
            personality.setSkill(SkillType.values()[i], input.getFloatOr("s_" + i, 0.0f));
    }
}
