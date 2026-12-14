package at.v3rtumnus.planman.fitness.engine;

public enum PainSide {
    LEFT("links"), RIGHT("rechts"), BOTH("beidseitig"), NONE(null);

    private final String labelDe;

    PainSide(String labelDe) {
        this.labelDe = labelDe;
    }

    public String labelDe() {
        return labelDe;
    }
}
