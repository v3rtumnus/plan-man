package at.v3rtumnus.planman.fitness.norms;

/** Sex of the norm tables. */
public enum Sex {
    MALE("Männer"), FEMALE("Frauen");

    private final String groupDe;

    Sex(String groupDe) {
        this.groupDe = groupDe;
    }

    public String groupDe() {
        return groupDe;
    }
}
