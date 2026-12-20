package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.conf.CurrentUser;
import at.v3rtumnus.planman.fitness.catalog.CatalogService;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService.BandInput;
import at.v3rtumnus.planman.fitness.catalog.EquipmentService;
import at.v3rtumnus.planman.fitness.catalog.dto.CatalogViews;
import at.v3rtumnus.planman.fitness.catalog.dto.ExerciseForm;
import at.v3rtumnus.planman.fitness.catalog.entity.Equipment;
import at.v3rtumnus.planman.fitness.catalog.entity.EquipmentLoadModel;
import at.v3rtumnus.planman.fitness.catalog.entity.Exercise;
import at.v3rtumnus.planman.fitness.catalog.entity.FigureReview;
import at.v3rtumnus.planman.fitness.device.DeviceService;
import at.v3rtumnus.planman.fitness.engine.BandHold;
import at.v3rtumnus.planman.fitness.engine.EngineInput;
import at.v3rtumnus.planman.fitness.norms.NormService;
import at.v3rtumnus.planman.fitness.norms.NormTest;
import at.v3rtumnus.planman.fitness.norms.Sex;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
import at.v3rtumnus.planman.fitness.planning.Weekdays;
import at.v3rtumnus.planman.fitness.planning.entity.FitnessProfile;
import at.v3rtumnus.planman.fitness.planning.entity.ScheduleSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** plan-man's Training section (D9): Programm, Einstellungen, Quellen; Woche is {@link TrainingWeekController}. */
@Controller
@RequestMapping("/training")
@RequiredArgsConstructor
public class TrainingPageController {

    private static final String SETTINGS = "redirect:/training/settings";

    private final CatalogService catalogService;
    private final EquipmentService equipmentService;
    private final DeviceService deviceService;
    private final PlanningService planning;
    private final NormService normService;
    @Value("${planman.fitness.app-url:https://training.altenburger.io}")
    private String appUrl;

    @GetMapping
    public String index() {
        return "redirect:/training/week";
    }

    @GetMapping("/program")
    public ModelAndView program() {
        ModelAndView mav = new ModelAndView("training/program");
        String user = CurrentUser.require();
        List<CatalogViews.Movement> movements = catalogService.program(user);
        mav.addObject("movements", movements);
        PlanningService.ProgramView program = planning.program(user);
        mav.addObject("program", program);
        Map<Long, String> images = new HashMap<>();
        movements.forEach(m -> {
            m.tracks().forEach(t -> t.rungs().forEach(r -> images.put(r.id(), r.imageUrl())));
            m.alternatives().forEach(r -> images.put(r.id(), r.imageUrl()));
        });
        mav.addObject("images", images);
        FitnessProfile profile = planning.profile(user).orElse(null);
        mav.addObject("comparisonReady", PlanningService.comparison(profile) != null);
        mav.addObject("comparisons", comparisons(profile));
        return mav;
    }

    /** Vergleich mit der Bevölkerung (D21): the last result of each test, placed in its age group. */
    public record ComparisonView(String labelDe, Integer value, LocalDate testedOn, LocalDate dueOn,
                                 NormService.Result result) {
    }

    private List<ComparisonView> comparisons(FitnessProfile p) {
        if (p == null) {
            return List.of();
        }
        return List.of(view(p, NormTest.PUSH_UPS, p.getPushUpMax(), p.getPushUpTestedOn()),
                view(p, NormTest.SIT_TO_STAND, p.getSitToStand(), p.getSitToStandTestedOn()));
    }

    private ComparisonView view(FitnessProfile p, NormTest test, Integer value, LocalDate testedOn) {
        NormService.Result result = value == null ? null
                : normService.compare(test, p.getSex(), p.getBirthDate(), testedOn, value).orElse(null);
        return new ComparisonView(test.labelDe(), value, testedOn,
                testedOn == null ? null : testedOn.plusDays(EngineInput.Comparison.DUE_DAYS), result);
    }

    @PostMapping("/settings/profile")
    public String saveProfile(@RequestParam(name = "birthDate", required = false)
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate birthDate,
                              @RequestParam(name = "sex", required = false) Sex sex,
                              RedirectAttributes redirect) {
        String user = CurrentUser.require();
        return done(redirect, SETTINGS, "Profil gespeichert", () -> planning.saveProfile(user, birthDate, sex));
    }

    @GetMapping("/program/exercise/{id}")
    public ModelAndView exercise(@PathVariable("id") long id) {
        Exercise exercise = catalogService.exercise(id);
        ModelAndView mav = new ModelAndView("training/exercise");
        mav.addObject("exercise", exercise);
        mav.addObject("cues", CatalogService.cues(exercise));
        mav.addObject("requirements", catalogService.requirementLabels(exercise));
        mav.addObject("rule", catalogService.ruleText(CurrentUser.require(), exercise));
        mav.addObject("bandHolds", BandHold.values());
        return mav;
    }

    @PostMapping("/program/exercise/{id}")
    public String saveExercise(@PathVariable("id") long id, @RequestParam("nameDe") String nameDe,
                               @RequestParam(name = "rangeMin", required = false) Integer rangeMin,
                               @RequestParam(name = "rangeMax", required = false) Integer rangeMax,
                               @RequestParam(name = "bandHold", required = false) BandHold bandHold,
                               @RequestParam(name = "setupDe", required = false) String setupDe,
                               @RequestParam(name = "cue", required = false) List<String> cues,
                               @RequestParam(name = "active", defaultValue = "false") boolean active,
                               RedirectAttributes redirect) {
        String back = "redirect:/training/program/exercise/" + id;
        return done(redirect, back, "Gespeichert", () -> catalogService.update(id,
                new ExerciseForm(nameDe, rangeMin, rangeMax, bandHold, setupDe, cues, active)));
    }

    /** passt / unklar for the 3D figure (§ 7.4 step 5). */
    @PostMapping("/program/exercise/{id}/figure")
    public String reviewFigure(@PathVariable("id") long id, @RequestParam("verdict") FigureReview verdict,
                               RedirectAttributes redirect) {
        String back = "redirect:/training/program/exercise/" + id;
        return done(redirect, back, verdict == FigureReview.ACCEPTED ? "Animation übernommen" : "Als unklar markiert",
                () -> catalogService.reviewFigure(id, verdict));
    }

    /** Zeitplan (§ 6.1): the queue follows on its next refresh. */
    @PostMapping("/settings/schedule")
    public String saveSchedule(@RequestParam("targetPerWeek") int targetPerWeek,
                               @RequestParam("sessionMinutes") int sessionMinutes,
                               @RequestParam(name = "preferredDay", required = false) List<String> preferredDays,
                               @RequestParam(name = "footballWeekday", required = false) String footballWeekday,
                               @RequestParam(name = "remindersEnabled", defaultValue = "false") boolean remindersEnabled,
                               @RequestParam(name = "reminderTime", required = false)
                               @DateTimeFormat(pattern = "HH:mm") LocalTime reminderTime,
                               RedirectAttributes redirect) {
        String user = CurrentUser.require();
        return done(redirect, SETTINGS, "Zeitplan gespeichert", () -> {
            boolean football = footballWeekday != null && !footballWeekday.isBlank();
            Set<DayOfWeek> days = preferredDays == null ? Set.of() : preferredDays.stream().map(Weekdays::parse)
                    .collect(Collectors.toSet());
            planning.saveSchedule(user, new PlanningService.ScheduleForm(targetPerWeek, sessionMinutes, days, football,
                    football ? Weekdays.parse(footballWeekday) : null, remindersEnabled, reminderTime));
        });
    }

    @GetMapping("/settings")
    public ModelAndView settings() {
        String user = CurrentUser.require();
        List<Equipment> equipment = equipmentService.equipment(user);
        Equipment bandSet = CatalogService.bandSet(equipment);
        ModelAndView mav = new ModelAndView("training/settings");
        mav.addObject("dumbbells", equipment.stream()
                .filter(e -> e.getLoadModel() == EquipmentLoadModel.DUMBBELL_STEPS).findFirst().orElse(null));
        mav.addObject("home", equipment.stream().filter(e -> e.getLoadModel() == EquipmentLoadModel.NONE).toList());
        mav.addObject("bandSet", bandSet);
        mav.addObject("grips", bandSet == null ? List.of() : EquipmentService.gripLabels(bandSet));
        mav.addObject("ladder", equipmentService.ladder(user));
        mav.addObject("unlocks", catalogService.exercisesNeeding());
        mav.addObject("bandColours", bandSet == null ? Map.of() : bandSet.getBands().stream()
                .collect(Collectors.toMap(b -> b.getId(), b -> b.getColourHex())));
        mav.addObject("devices", deviceService.devices(user));
        ScheduleSettings schedule = planning.settings(user);
        mav.addObject("schedule", schedule);
        mav.addObject("preferred", Weekdays.parseList(schedule.getPreferredDays()).stream()
                .map(Weekdays::code).toList());
        mav.addObject("weekdays", TrainingWeekController.weekdays());
        mav.addObject("appUrl", appUrl);
        mav.addObject("profile", planning.profile(user).orElse(null));
        return mav;
    }

    /** A one-time code for the training app, shown once (§ 6.4). */
    @PostMapping("/settings/devices/pair")
    public String pairDevice(RedirectAttributes redirect) {
        DeviceService.NewCode code = deviceService.newCode(CurrentUser.require());
        redirect.addFlashAttribute("pairingCode", code.code());
        redirect.addFlashAttribute("pairingQr", PairingQr.svg(appUrl + "/#pair=" + code.code()));
        redirect.addFlashAttribute("pairingExpires", code.expiresAt().toLocalTime().withSecond(0).withNano(0));
        return SETTINGS;
    }

    @PostMapping("/settings/devices/{id}/revoke")
    public String revokeDevice(@PathVariable("id") long id, RedirectAttributes redirect) {
        return done(redirect, SETTINGS, "Gerät widerrufen", () -> deviceService.revoke(CurrentUser.require(), id));
    }

    @PostMapping("/settings/steps")
    public String addStep(@RequestParam("kg") BigDecimal kg, RedirectAttributes redirect) {
        return done(redirect, SETTINGS, "Stufe hinzugefügt", () -> equipmentService.addStep(CurrentUser.require(), kg));
    }

    @PostMapping("/settings/steps/{id}/toggle")
    public String toggleStep(@PathVariable("id") long id, RedirectAttributes redirect) {
        return done(redirect, SETTINGS, null, () -> equipmentService.toggleStep(CurrentUser.require(), id));
    }

    @PostMapping("/settings/home")
    public String home(@RequestParam(name = "active", required = false) List<Long> active,
                       RedirectAttributes redirect) {
        return done(redirect, SETTINGS, "Gespeichert", () -> equipmentService.setHome(CurrentUser.require(), active));
    }

    @PostMapping("/settings/bands")
    public String bands(@RequestParam("bandId") List<Long> ids, @RequestParam("colour") List<String> colours,
                        @RequestParam("label") List<String> labels, @RequestParam("kg") List<BigDecimal> kgs,
                        @RequestParam(name = "grip", required = false) List<String> grips,
                        RedirectAttributes redirect) {
        return done(redirect, SETTINGS, "Bänder gespeichert", () -> {
            if (colours.size() != ids.size() || labels.size() != ids.size() || kgs.size() != ids.size()) {
                throw new IllegalArgumentException("Bänder unvollständig");
            }
            List<BandInput> inputs = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                inputs.add(new BandInput(ids.get(i), colours.get(i), labels.get(i), kgs.get(i)));
            }
            equipmentService.saveBands(CurrentUser.require(), inputs, grips);
        });
    }

    @PostMapping("/settings/levels/{id}/toggle")
    public String toggleLevel(@PathVariable("id") long id, RedirectAttributes redirect) {
        return done(redirect, SETTINGS, null, () -> equipmentService.toggleLevel(CurrentUser.require(), id));
    }

    @GetMapping("/sources")
    public ModelAndView sources() {
        ModelAndView mav = new ModelAndView("training/sources");
        mav.addObject("rows", catalogService.sources());
        return mav;
    }

    private static String done(RedirectAttributes redirect, String target, String success, Runnable action) {
        return done(redirect, target, success, () -> {
            action.run();
            return null;
        });
    }

    private static String done(RedirectAttributes redirect, String target, String success, Supplier<?> action) {
        try {
            action.get();
            if (success != null) {
                redirect.addFlashAttribute("successMessage", success);
            }
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return target;
    }
}
