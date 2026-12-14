package at.v3rtumnus.planman.fitness.catalog.dto;

import java.util.List;

/** Read models of the Programm and Quellen pages. */
public final class CatalogViews {

    private CatalogViews() {
    }

    /**
     * One exercise card. status: locked (missing equipment), inactive, alt (alternative), later; note: what
     * unlocks it or which equipment is missing.
     */
    public record Rung(long id, String name, String imageUrl, String status, String note, boolean missingImages) {
    }

    public record TrackView(String code, String label, List<Rung> rungs) {
    }

    /** A movement (Knie, Hüfte, …) with its tracks and alternatives. */
    public record Movement(String label, List<TrackView> tracks, List<Rung> alternatives) {
    }

    public record SourceRow(String exerciseName, String startUrl, String endUrl, String source, String sourceRef,
                            String license) {
    }
}
