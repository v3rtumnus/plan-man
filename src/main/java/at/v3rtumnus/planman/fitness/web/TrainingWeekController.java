package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.conf.CurrentUser;
import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.FitnessAppService;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.engine.Scheduler;
import at.v3rtumnus.planman.fitness.planning.PlanningService;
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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** *Training → Woche* (§ 6.1): the week, football this week, the next session with Verschieben / Überspringen. */
@Controller
@RequestMapping("/training/week")
@RequiredArgsConstructor
public class TrainingWeekController {

    static final int EVENTS = 8;
    private static final int LATER = 3;

    private final FitnessAppService appService;
    private final PlanningService planning;
    @Value("${planman.fitness.app-url:https://training.altenburger.io}")
    private String appUrl;

    /** A weekday for the football select: {@code TUE} / "Di". */
    public record WeekdayOption(String code, String labelDe) {
    }

    @GetMapping
    public ModelAndView week(@RequestParam(name = "date", required = false)
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        String user = CurrentUser.require();
        LocalDate today = planning.today();
        LocalDate monday = (date == null ? today : date).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Dto.Week week = appService.week(user, monday);
        List<Dto.Session> upcoming = appService.upcoming(user, LATER + 1).sessions();
        ModelAndView mav = new ModelAndView("training/week");
        mav.addObject("week", week);
        mav.addObject("monday", monday);
        mav.addObject("sunday", monday.plusDays(6));
        mav.addObject("today", today);
        mav.addObject("next", upcoming.isEmpty() ? null : upcoming.getFirst());
        mav.addObject("later", upcoming.size() > 1 ? upcoming.subList(1, upcoming.size()) : List.of());
        mav.addObject("events", planning.recentEvents(user, EVENTS));
        mav.addObject("paused", planning.paused(user));
        mav.addObject("weekdays", weekdays());
        mav.addObject("appUrl", appUrl);
        return mav;
    }

    @PostMapping("/football")
    public String football(@RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           @RequestParam(name = "planned", defaultValue = "false") boolean planned,
                           @RequestParam(name = "weekday", required = false) String weekday,
                           RedirectAttributes redirect) {
        String user = CurrentUser.require();
        return done(redirect, date, null, () -> appService.football(user, Scheduler.isoWeek(date),
                new Dto.FootballRequest(planned, planned ? weekday : null)));
    }

    @PostMapping("/session/{id}/skip")
    public String skip(@PathVariable("id") long id, RedirectAttributes redirect) {
        String user = CurrentUser.require();
        return done(redirect, null, "Übersprungen", () -> appService.skip(user, id,
                new Dto.SkipRequest(UUID.randomUUID().toString(), "OTHER", null)));
    }

    @PostMapping("/session/{id}/reschedule")
    public String reschedule(@PathVariable("id") long id,
                             @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             RedirectAttributes redirect) {
        String user = CurrentUser.require();
        return done(redirect, date, "Verschoben", () -> appService.reschedule(user, id,
                new Dto.RescheduleRequest(UUID.randomUUID().toString(), date)));
    }

    static List<WeekdayOption> weekdays() {
        return Arrays.stream(DayOfWeek.values()).map(d -> new WeekdayOption(d.name().substring(0, 3),
                d.getDisplayName(TextStyle.SHORT, Locale.GERMAN).replace(".", ""))).toList();
    }

    private static String done(RedirectAttributes redirect, LocalDate date, String success, Runnable action) {
        try {
            action.run();
            if (success != null) {
                redirect.addFlashAttribute("successMessage", success);
            }
        } catch (FitnessProblem | IllegalArgumentException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return date == null ? "redirect:/training/week" : "redirect:/training/week?date=" + date;
    }
}
