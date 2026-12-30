package at.v3rtumnus.planman.fitness.web;

import at.v3rtumnus.planman.conf.CurrentUser;
import at.v3rtumnus.planman.fitness.progress.ProgressService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

/** plan-man's Training section (D9): *Fortschritt* (phase 2b-1). */
@Controller
@RequestMapping("/training")
@RequiredArgsConstructor
public class TrainingProgressController {

    private final ProgressService progressService;

    @GetMapping("/progress")
    public ModelAndView progress() {
        ModelAndView mav = new ModelAndView("training/progress");
        mav.addObject("progress", progressService.progress(CurrentUser.require()));
        return mav;
    }
}
