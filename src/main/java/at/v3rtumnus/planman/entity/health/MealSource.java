package at.v3rtumnus.planman.entity.health;

/** How a meal got into the log. */
public enum MealSource {
    /** Recognised by the model from a sentence and/or photo, then reviewed. */
    AI,
    /** One tap on a saved meal ("Schnell wieder"). */
    SAVED,
    /** One tap on "wie gestern": a copy of an earlier meal. */
    REPEAT,
    /** Entered by hand on the review form. */
    MANUAL,
    /** Scanned barcode (H7, removed 2026-12-14); kept so older meals still load. */
    BARCODE
}
