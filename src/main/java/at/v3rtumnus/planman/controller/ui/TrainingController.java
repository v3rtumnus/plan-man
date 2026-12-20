package at.v3rtumnus.planman.controller.ui;

import at.v3rtumnus.planman.entity.health.Workout;
import at.v3rtumnus.planman.service.health.TrainingService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

/** Training: football (Gespielt / Fällt aus) and the sessions the training app booked (D20). */
@Controller
@RequestMapping("/health/training")
@RequiredArgsConstructor
public class TrainingController {

    private static final Set<String> RETURN_PATHS = Set.of("/health", "/health/training");

    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN);

    private final TrainingService trainingService;

    @Value("${planman.fitness.app-url:https://training.altenburger.io}")
    private String appUrl;

    @GetMapping
    public ModelAndView training(@RequestParam(name = "date", required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate day = day(date);
        ModelAndView mav = new ModelAndView("health/training");
        mav.addObject("week", trainingService.week());
        mav.addObject("recent", trainingService.recent());
        mav.addObject("date", day);
        mav.addObject("pastDay", day.isBefore(trainingService.today()) ? DAY_FORMAT.format(day) : null);
        mav.addObject("football", trainingService.footballState(day));
        mav.addObject("footballMinutes", trainingService.footballMinutes());
        mav.addObject("appUrl", appUrl);
        return mav;
    }

    @PostMapping("/football")
    public String football(@RequestParam("answer") String answer,
                           @RequestParam(name = "returnTo", defaultValue = "/health/training") String returnTo,
                           @RequestParam(name = "date", required = false)
                           @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                           RedirectAttributes redirect) {
        LocalDate day = day(date);
        switch (answer) {
            case "played" -> {
                Workout workout = trainingService.logFootball(day);
                redirect.addFlashAttribute("successMessage", "Fußball eingetragen"
                        + (workout.getBonusKcal() > 0 ? ": +" + workout.getBonusKcal() + " kcal" : ""));
            }
            case "cancelled" -> trainingService.cancelFootball(day);
            default -> trainingService.resetFootball(day);
        }
        if (day.isBefore(trainingService.today())) {
            return "redirect:" + trainingPath(day);
        }
        return "redirect:" + (RETURN_PATHS.contains(returnTo) ? returnTo : "/health/training");
    }

    /** {@code returnTo=day} goes back to the day on Heute (past days list their training there). */
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable("id") Long id,
                         @RequestParam(name = "date", required = false)
                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                         @RequestParam(name = "returnTo", required = false) String returnTo,
                         RedirectAttributes redirect) {
        trainingService.delete(id);
        redirect.addFlashAttribute("successMessage", "Training gelöscht");
        if ("day".equals(returnTo)) {
            return "redirect:" + HealthController.dayPath(date, trainingService.today());
        }
        return "redirect:" + trainingPath(day(date));
    }

    private LocalDate day(LocalDate date) {
        LocalDate today = trainingService.today();
        return date == null || date.isAfter(today) ? today : date;
    }

    private String trainingPath(LocalDate day) {
        return day.isBefore(trainingService.today()) ? "/health/training?date=" + day : "/health/training";
    }
}
