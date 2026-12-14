package at.v3rtumnus.planman.fitness.engine;

/** Technique ladder at the top of the load range (§ 4.6.1). */
public enum Technique {
    NORMAL(null),
    SLOW_ECCENTRIC("3 Sekunden absenken"),
    PAUSE("2 Sekunden Pause unten"),
    ONE_AND_HALF("Eineinhalb-Wiederholungen");

    private final String labelDe;

    Technique(String labelDe) {
        this.labelDe = labelDe;
    }

    public String labelDe() {
        return labelDe;
    }

    /** The next rung of the ladder, or null at the end. */
    public Technique next() {
        return this == ONE_AND_HALF ? null : values()[ordinal() + 1];
    }
}
