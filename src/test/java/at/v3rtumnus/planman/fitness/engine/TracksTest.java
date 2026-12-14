package at.v3rtumnus.planman.fitness.engine;

import at.v3rtumnus.planman.fitness.engine.Tracks.Progress;
import at.v3rtumnus.planman.fitness.engine.Tracks.Rung;
import at.v3rtumnus.planman.fitness.engine.Tracks.RungStatus;
import at.v3rtumnus.planman.fitness.engine.Tracks.TrackView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static at.v3rtumnus.planman.fitness.engine.EngineFixture.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TracksTest {

    private static Map<String, RungStatus> statuses(TrackView view) {
        return view.rungs().stream().collect(Collectors.toMap(Rung::exercise, Rung::status));
    }

    private static Map<String, Progress> progress(EngineInput in) {
        Map<String, Progress> result = new java.util.HashMap<>();
        Tracks.all(in).forEach(t -> result.put(t.track(), t.progress()));
        return result;
    }

    @Test
    @DisplayName("T23 a pull-up bar unlocks the chin-up without code")
    void newEquipment() {
        In in = new In().state(bandState("band-overhead-pulldown", "Grün", 1, 15));
        assertThat(statuses(Tracks.track(in.build(), "PULLDOWN"))).containsExactlyInAnyOrderEntriesOf(Map.of(
                "band-overhead-pulldown", RungStatus.CURRENT, "single-arm-band-pulldown", RungStatus.NEXT,
                "chin-up", RungStatus.LOCKED, "pull-up", RungStatus.LOCKED));

        Set<String> withBar = new HashSet<>(HOME);
        withBar.add("PULLUP_BAR");
        in.gear = gear(withBar);
        TrackView pulldown = Tracks.track(in.build(), "PULLDOWN");
        assertThat(statuses(pulldown)).containsEntry("chin-up", RungStatus.READY).containsEntry("pull-up",
                RungStatus.LATER);
        assertThat(pulldown.progress().textDe()).isEqualTo("noch 6 Stufen bis Schwarz");
        assertThat(Catalog.eligible(CATALOG.get("chin-up"), withBar)).isTrue();
    }

    @Test
    @DisplayName("Progress bars towards the next rung")
    void progressBars() {
        Map<String, Progress> progress = progress(new In().build());

        assertThat(progress.get("HIP_HINGE").textDe()).isEqualTo("noch 2 Stufen bis 2 × 18 kg × 12");
        assertThat(progress.get("HIP_HINGE").fraction()).isCloseTo(10 / 12.0, within(1e-9));
        assertThat(progress.get("OHP_DB").textDe()).isEqualTo("noch 2 Stufen bis 2 × 10 kg × 12");
        assertThat(progress.get("KNEE_UNILATERAL").textDe()).isEqualTo("8 von 12 Wdh. bei 11,5 kg × 12");
        assertThat(progress.get("HIP_BRIDGE").textDe()).isEqualTo("12 von 15 Wdh. bei 16 kg × 15");
        assertThat(progress.get("KNEE_BILATERAL").textDe()).isEqualTo("bis 24 kg");
        assertThat(progress.get("KNEE_BILATERAL").fraction()).isCloseTo(11 / 15.0, within(1e-9));
        assertThat(progress.get("PUSH_UP").textDe()).isEqualTo("15 von 25 im Test");
        assertThat(progress.get("PUSH_UP").fraction()).isEqualTo(0.6);
        assertThat(progress.get("CORE_PLANK")).isNull();
        assertThat(progress.get("ADDUCTOR").textDe()).isEqualTo("20 von 30 s");
        assertThat(progress.get("NORDIC").textDe()).isEqualTo("6 von 8 Wdh.");
        assertThat(progress.get("SHOULDER_REAR").textDe()).isEqualTo("noch 5 Stufen bis Blau · Griff sehr kurz");
        assertThat(progress.get("CORE_ANTI_ROTATION").textDe()).isEqualTo("braucht Türanker");
        assertThat(progress.get("ROW").textDe()).isEqualTo("bis 24 kg");
        assertThat(progress.get("SHOULDER_ROTATION")).isNull();
        assertThat(progress.get("OHP_BW")).isNull();
        assertThat(progress.get("PULLDOWN")).isEqualTo(new Progress(0, null));
        assertThat(statuses(Tracks.track(new In().build(), "OHP_BW"))).containsExactlyInAnyOrderEntriesOf(Map.of(
                "pike-push-up", RungStatus.NEXT, "pike-push-up-elevated", RungStatus.LATER));
        assertThat(statuses(Tracks.track(new In().build(), "KNEE_UNILATERAL"))).containsExactlyInAnyOrderEntriesOf(
                Map.of("split-squat", RungStatus.MASTERED, "reverse-lunge", RungStatus.MASTERED,
                        "bulgarian-split-squat", RungStatus.CURRENT, "single-leg-box-squat", RungStatus.NEXT));
    }

    @Test
    @DisplayName("Reps-only and reached band rules, push-up test without result")
    void otherProgress() {
        In in = new In();
        in.pushUpMax = null;
        in.trackRungs.put("PUSH_UP", "incline-push-up");
        in.state(bandState("face-pull-seated", "Blau", 3, 18));
        in.state(bodyweight("incline-push-up", 10));
        Map<String, Progress> progress = progress(in.build());

        assertThat(progress.get("PUSH_UP").textDe()).isEqualTo("0 von 8 im Test");
        assertThat(progress.get("SHOULDER_REAR").textDe()).isEqualTo("18 von 20 Wdh. bei Blau · Griff sehr kurz");

        in.templates.put("A", in.templates.get("A").replacing("goblet-squat", "bodyweight-squat"));
        in.state(bodyweight("bodyweight-squat", 16));
        assertThat(progress(in.build()).get("KNEE_BILATERAL").textDe()).isEqualTo("16 von 20 Wdh.");
    }

    @Test
    @DisplayName("Unlock rules on a session's sets")
    void unlockRules() {
        Catalog.UnlockRule reverseFly = CATALOG.get("reverse-fly").unlockRule();
        assertThat(Tracks.holds(reverseFly, GEAR, sets("face-pull-seated", band("Blau", 3), 1, 20, 20))).isTrue();
        assertThat(Tracks.holds(reverseFly, GEAR, sets("face-pull-seated", band("Blau", 2), 1, 20, 20))).isFalse();
        assertThat(Tracks.holds(reverseFly, GEAR, sets("face-pull-seated", band("Schwarz", 1), 1, 20, 20))).isTrue();
        assertThat(Tracks.holds(reverseFly, GEAR, sets("face-pull-seated", Load.NONE, 1, 20, 20))).isFalse();
        assertThat(Tracks.holds(reverseFly, GEAR, sets("face-pull-seated", band("Blau", 3), 0, 20, 20))).isFalse();

        Catalog.UnlockRule sidePlank = CATALOG.get("side-plank").unlockRule();
        assertThat(Tracks.holds(sidePlank, GEAR, holds("plank", 10, 60, 62))).isTrue();
        assertThat(Tracks.holds(sidePlank, GEAR, holds("plank", 0, 60, 62))).isFalse();
        assertThat(Tracks.holds(sidePlank, GEAR, holds("plank", 10, 55))).isFalse();
        assertThat(Tracks.holds(sidePlank, GEAR, List.of())).isFalse();

        Catalog.UnlockRule singleLegRdl = CATALOG.get("single-leg-rdl").unlockRule();
        assertThat(Tracks.holds(singleLegRdl, GEAR, sets("romanian-deadlift", Load.dumbbell("18"), 1, 12, 12)))
                .isTrue();
        assertThat(Tracks.holds(singleLegRdl, GEAR, sets("romanian-deadlift", Load.dumbbell("16"), 1, 12, 12)))
                .isFalse();
        assertThat(Tracks.holds(singleLegRdl, GEAR, sets("romanian-deadlift", Load.NONE, 1, 12))).isFalse();
        assertThat(Tracks.holds(singleLegRdl, GEAR, sets("romanian-deadlift", Load.dumbbell("18"), 1, 11, 12)))
                .isFalse();
        assertThat(Tracks.holds(sidePlank, GEAR, List.of(new SessionLog.SetResult(0, "plank", 1, 12, 1, null, null,
                null, null)))).isFalse();
        assertThat(Tracks.holds(new Catalog.UnlockRule("plank", null, null, null, null, null, null, null, null, 10),
                GEAR, holds("plank", 10, 30).stream().map(s -> new SessionLog.SetResult(0, "plank", 1, null, null,
                        30, null, null, null)).toList())).isFalse();
    }

    @Test
    @DisplayName("Stored unlocks count as ready; rungs without rule are never ready")
    void ready() {
        In in = new In();
        assertThat(Tracks.ready(in.build(), CATALOG.get("single-leg-box-squat"))).isFalse();
        in.unlocked.add("single-leg-box-squat");
        assertThat(Tracks.ready(in.build(), CATALOG.get("single-leg-box-squat"))).isTrue();
        assertThat(Tracks.ready(in.build(), CATALOG.get("goblet-squat"))).isFalse();
        assertThat(Tracks.ready(in.build(), CATALOG.get("bodyweight-squat"))).isFalse();
    }
}
