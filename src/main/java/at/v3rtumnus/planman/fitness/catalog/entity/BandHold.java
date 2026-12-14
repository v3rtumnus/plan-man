package at.v3rtumnus.planman.fitness.catalog.entity;

/** Where a band is held (D15); shown as a badge. */
public enum BandHold {
    UNDER_FEET("Band unter den Füßen"),
    AROUND_FEET("Band um die Füße"),
    AROUND_BACK("Band um den Rücken"),
    HANDS("Band zwischen den Händen"),
    DOOR_ANCHOR("Band im Türanker");

    private final String labelDe;

    BandHold(String labelDe) {
        this.labelDe = labelDe;
    }

    public String labelDe() {
        return labelDe;
    }
}
