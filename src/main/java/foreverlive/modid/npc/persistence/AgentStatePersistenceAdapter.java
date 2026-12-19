package foreverlive.modid.npc.persistence;

import foreverlive.modid.domain.agent.AgentPersonality;
import foreverlive.modid.domain.agent.AgentState;
import foreverlive.modid.domain.agent.WorkMotivation;
import foreverlive.modid.domain.agent.AttributeType;
import foreverlive.modid.domain.agent.NeedState;
import foreverlive.modid.domain.agent.PersonalityTrait;
import foreverlive.modid.domain.agent.SkillType;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.npc.components.proccessing.NeedType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Minecraft persistence boundary for the domain-owned agent aggregate.
 *
 * <p>The domain model never reads NBT. This adapter translates stable domain
 * identifiers and values to the Minecraft save format.</p>
 */
public final class AgentStatePersistenceAdapter {
    public void save(AgentState state, ValueOutput output) {
        output.putString("agent_id", state.id().toString());

        for (NeedType type : NeedType.values()) {
            NeedState need = state.getNeed(type.id());
            if (need != null) {
                output.putFloat(type.id().value(), need.getValue());
            }
        }

        output.putFloat("work_need_income", state.workMotivation().needForIncome());
        output.putFloat("work_willingness", state.workMotivation().willingness());
        savePersonality(state.personality(), output);
    }

    public void load(AgentState state, ValueInput input, NeedType[] availableNeeds) {
        String savedActorId = input.getStringOr("agent_id", "");
        if (!savedActorId.isBlank()) {
            try {
                state.restoreIdentity(ActorId.parse(savedActorId));
            } catch (IllegalArgumentException ignored) {
                // Keep the freshly generated identity when persisted data is malformed.
            }
        }

        for (NeedType type : availableNeeds) {
            float savedValue = input.getFloatOr(type.id().value(), 100.0f);
            NeedState need = state.getNeed(type.id());
            if (need == null) {
                need = new NeedState(1.0f, 40.0f, 1.0f, type.isPersistent(), savedValue);
                state.configureNeed(type.id(), need);
            } else {
                need.setValue(savedValue);
            }
        }

        state.setWorkMotivation(new WorkMotivation(
                input.getFloatOr("work_need_income", 50.0f),
                input.getFloatOr("work_willingness", 50.0f)));
        loadPersonality(state.personality(), input);
    }

    private static void savePersonality(AgentPersonality personality, ValueOutput output) {
        output.putFloat("m", personality.getMood());
        long traitMask = 0L;
        for (PersonalityTrait trait : personality.getTraits()) {
            traitMask |= 1L << trait.ordinal();
        }
        output.putLong("t", traitMask);

        for (int i = 0; i < AttributeType.values().length; i++) {
            output.putFloat("a_" + i, personality.getAttribute(AttributeType.values()[i]));
        }
        for (int i = 0; i < SkillType.values().length; i++) {
            output.putFloat("s_" + i, personality.getSkill(SkillType.values()[i]));
        }
    }

    private static void loadPersonality(AgentPersonality personality, ValueInput input) {
        personality.setMood(input.getFloatOr("m", 50.0f));
        long traitMask = input.getLongOr("t", 0L);
        for (PersonalityTrait trait : PersonalityTrait.values()) {
            if ((traitMask & (1L << trait.ordinal())) != 0L) {
                personality.addTrait(trait);
            }
        }
        for (int i = 0; i < AttributeType.values().length; i++) {
            personality.setAttribute(AttributeType.values()[i], input.getFloatOr("a_" + i, 0.0f));
        }
        for (int i = 0; i < SkillType.values().length; i++) {
            personality.setSkill(SkillType.values()[i], input.getFloatOr("s_" + i, 0.0f));
        }
    }
}
