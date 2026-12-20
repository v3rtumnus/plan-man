package at.v3rtumnus.planman.fitness.norms;

/** The comparison tests and the source of their norms. */
public enum NormTest {
    PUSH_UPS("Liegestütze am Stück", "CSEP Kanada"),
    SIT_TO_STAND("Aufstehen in 1 Minute", "Schweiz, Strassmann 2013");

    private final String labelDe;
    private final String sourceDe;

    NormTest(String labelDe, String sourceDe) {
        this.labelDe = labelDe;
        this.sourceDe = sourceDe;
    }

    public String labelDe() {
        return labelDe;
    }

    public String sourceDe() {
        return sourceDe;
    }
}
