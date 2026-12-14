package at.v3rtumnus.planman.fitness.catalog.dto;

import at.v3rtumnus.planman.fitness.catalog.entity.BandHold;

import java.util.List;

/** Editable fields of an exercise (Programm → Übung). Ranges are reps, or seconds for holds. */
public record ExerciseForm(String nameDe, Integer rangeMin, Integer rangeMax, BandHold bandHold, String setupDe,
                           List<String> cues, boolean active) {
}
