package foreverlive.modid.domain.agent;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Pure domain model for an agent's temperament, traits, attributes, and skills. */
public final class AgentPersonality {
    private float mood = 50.0f;
    private final EnumSet<PersonalityTrait> traits = EnumSet.noneOf(PersonalityTrait.class);
    private final Map<AttributeType, Float> attributes = new EnumMap<>(AttributeType.class);
    private final Map<SkillType, Float> skills = new EnumMap<>(SkillType.class);

    public float getMood() { return mood; }
    public void setMood(float value) { mood = clamp(value, 0.0f, 100.0f); }

    public void addTrait(PersonalityTrait trait) {
        Objects.requireNonNull(trait, "trait");
        for (PersonalityTrait conflict : trait.conflicts()) traits.remove(conflict);
        traits.add(trait);
    }
    public void removeTrait(PersonalityTrait trait) { traits.remove(Objects.requireNonNull(trait, "trait")); }
    public boolean hasTrait(PersonalityTrait trait) { return traits.contains(Objects.requireNonNull(trait, "trait")); }
    public Set<PersonalityTrait> getTraits() {
        return Collections.unmodifiableSet(EnumSet.copyOf(traits));
    }

    public float getAttribute(AttributeType type) {
        return attributes.getOrDefault(Objects.requireNonNull(type, "type"), 0.0f);
    }
    public void setAttribute(AttributeType type, float value) {
        attributes.put(Objects.requireNonNull(type, "type"), clamp(value, 0.0f, 20.0f));
    }

    public float getSkill(SkillType type) {
        return skills.getOrDefault(Objects.requireNonNull(type, "type"), 0.0f);
    }
    public void setSkill(SkillType type, float value) {
        skills.put(Objects.requireNonNull(type, "type"), clamp(value, 0.0f, 100.0f));
    }

    public Map<AttributeType, Float> attributes() { return Collections.unmodifiableMap(attributes); }
    public Map<SkillType, Float> skills() { return Collections.unmodifiableMap(skills); }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.clamp(value, min, max) : min;
    }
}
