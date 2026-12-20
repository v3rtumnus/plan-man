package at.v3rtumnus.planman.dto.health;

/** "Diese Woche: Training 1 von 3 · Fußball offen" (Monday to Sunday; training = sessions of the training app). */
public record TrainingWeek(int sessions, int target, FootballState football) {

    public String footballLabel() {
        return switch (football) {
            case PLAYED -> "Fußball gespielt";
            case CANCELLED -> "Fußball fällt aus";
            case NOT_ASKED -> "kein Fußball";
            default -> "Fußball offen";
        };
    }
}
