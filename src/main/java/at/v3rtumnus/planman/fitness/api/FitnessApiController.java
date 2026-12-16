package at.v3rtumnus.planman.fitness.api;

import at.v3rtumnus.planman.conf.CurrentUser;
import at.v3rtumnus.planman.fitness.FitnessProblem;
import at.v3rtumnus.planman.fitness.api.dto.Dto;
import at.v3rtumnus.planman.fitness.device.DeviceAuthentication;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** The training app's API, as specified in {@code static/fitness/openapi.yaml}. */
@RestController
@RequestMapping("/api/fitness")
@RequiredArgsConstructor
public class FitnessApiController {

    private final FitnessAppService service;

    @PostMapping("/devices/pair")
    public ResponseEntity<Dto.PairResponse> pair(@Valid @RequestBody Dto.PairRequest request,
                                                 @RequestHeader(AppVersionInterceptor.HEADER) String appVersion) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.pair(request, appVersion));
    }

    @GetMapping("/me")
    public Dto.Me me() {
        return service.me(CurrentUser.require(), deviceId());
    }

    @GetMapping("/sessions/next")
    public ResponseEntity<Dto.Session> next() {
        return service.next(CurrentUser.require()).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/sessions/upcoming")
    public Dto.Upcoming upcoming(@RequestParam(name = "count", defaultValue = "3") int count) {
        if (count < 1 || count > 5) {
            throw FitnessProblem.badRequest("count muss zwischen 1 und 5 liegen.");
        }
        return service.upcoming(CurrentUser.require(), count);
    }

    @GetMapping("/sessions/{sessionId}")
    public Dto.Session session(@PathVariable("sessionId") long sessionId) {
        return service.session(CurrentUser.require(), sessionId);
    }

    @PostMapping("/sessions/{sessionId}/start")
    public Dto.Session start(@PathVariable("sessionId") long sessionId,
                             @Valid @RequestBody Dto.StartRequest request) {
        return service.start(CurrentUser.require(), sessionId, request);
    }

    @PostMapping("/sessions/{sessionId}/log")
    public ResponseEntity<Dto.LogResult> log(@PathVariable("sessionId") long sessionId,
                                             @Valid @RequestBody Dto.SessionLog request) {
        String user = CurrentUser.require();
        FitnessAppService.Logged logged;
        try {
            logged = service.log(user, deviceId(), sessionId, request);
        } catch (DataIntegrityViolationException e) {
            // the same log arrived twice at the same time: the other request stored it
            logged = service.duplicate(user, sessionId, request.clientLogId())
                    .orElseThrow(() -> FitnessProblem.conflict("Diese Einheit ist schon gespeichert (anderes Log)."));
        }
        return ResponseEntity.status(logged.created() ? HttpStatus.CREATED : HttpStatus.OK).body(logged.result());
    }

    @PostMapping("/sessions/{sessionId}/skip")
    public Dto.Session skip(@PathVariable("sessionId") long sessionId, @Valid @RequestBody Dto.SkipRequest request) {
        return service.skip(CurrentUser.require(), sessionId, request);
    }

    @PostMapping("/sessions/{sessionId}/reschedule")
    public Dto.Week reschedule(@PathVariable("sessionId") long sessionId,
                               @Valid @RequestBody Dto.RescheduleRequest request) {
        return service.reschedule(CurrentUser.require(), sessionId, request);
    }

    @GetMapping("/week")
    public Dto.Week week(@RequestParam(name = "date", required = false)
                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.week(CurrentUser.require(), date);
    }

    @PutMapping("/weeks/{isoWeek}/football")
    public Dto.Week football(@PathVariable("isoWeek") String isoWeek,
                             @Valid @RequestBody Dto.FootballRequest request) {
        return service.football(CurrentUser.require(), isoWeek, request);
    }

    @GetMapping("/pain-flags/open")
    public List<Dto.OpenPainFlag> openPainFlags() {
        return service.openPainFlags(CurrentUser.require());
    }

    @GetMapping("/sources")
    public List<Dto.MediaSource> sources() {
        return service.sources(CurrentUser.require());
    }

    private static Long deviceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof DeviceAuthentication device ? device.deviceId() : null;
    }
}
