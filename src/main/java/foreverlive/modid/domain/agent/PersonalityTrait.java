package foreverlive.modid.domain.agent;

/** Behavioral dispositions; conflicts are domain rules, not Minecraft entity types. */
public enum PersonalityTrait {
    GLUTTON,
    ASCETIC,
    BRAVE,
    COWARD;

    public PersonalityTrait[] conflicts() {
        return switch (this) {
            case GLUTTON -> new PersonalityTrait[]{ASCETIC};
            case ASCETIC -> new PersonalityTrait[]{GLUTTON};
            case BRAVE -> new PersonalityTrait[]{COWARD};
            case COWARD -> new PersonalityTrait[]{BRAVE};
        };
    }
}
