package foreverlive.modid.domain.social;

/** Independent kinds of social ties with stable persisted identifiers. */
public enum RelationshipType {
    FAMILIARITY("familiarity"),
    TRUST("trust"),
    AFFECTION("affection"),
    RESPECT("respect"),
    FEAR("fear"),
    RIVALRY("rivalry"),
    HOSTILITY("hostility"),
    KINSHIP("kinship"),
    DEBT("debt"),
    OBLIGATION("obligation");

    private final String id;

    RelationshipType(String id) { this.id = id; }

    public String id() { return id; }

    public static RelationshipType fromId(String id) {
        for (RelationshipType type : values()) {
            if (type.id.equals(id)) return type;
        }
        throw new IllegalArgumentException("Unknown relationship type: " + id);
    }
}
