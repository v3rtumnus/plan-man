package at.v3rtumnus.planman.fitness.engine;

import lombok.With;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Plan A or B of a block: slots grouped into supersets (§ 4.2). */
public record Template(String code, List<Slot> slots) {

    /**
     * One exercise of a superset. {@code group} numbers the superset, {@code position} the place in it; every slot
     * belongs to one track; {@code rounds} are the sets of this exercise.
     */
    @With
    public record Slot(long id, int group, int position, Priority priority, String trackCode, String exercise,
                       int rounds, int rirTarget) {
    }

    public Template {
        slots = List.copyOf(slots);
    }

    /** The supersets in group order, each in position order. */
    public List<List<Slot>> groups() {
        Map<Integer, List<Slot>> groups = new TreeMap<>();
        slots.stream().sorted(Comparator.comparingInt(Slot::group).thenComparingInt(Slot::position))
                .forEach(s -> groups.computeIfAbsent(s.group(), g -> new ArrayList<>()).add(s));
        return List.copyOf(groups.values());
    }

    public List<Slot> partners(Slot slot) {
        return slots.stream().filter(s -> s.group() == slot.group() && s.id() != slot.id()).toList();
    }

    public Template replacing(String oldExercise, String newExercise) {
        return new Template(code, slots.stream()
                .map(s -> s.exercise().equals(oldExercise) ? s.withExercise(newExercise) : s).toList());
    }
}
