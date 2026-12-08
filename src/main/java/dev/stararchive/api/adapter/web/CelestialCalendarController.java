package dev.stararchive.api.adapter.web;

import dev.stararchive.api.adapter.web.RequestJson.RequestProblem;
import dev.stararchive.api.application.calendar.CalendarDates.Rejection;
import dev.stararchive.api.application.calendar.CelestialCalendarService;
import dev.stararchive.api.application.calendar.CelestialCalendarService.IngressSchedule;
import dev.stararchive.api.application.calendar.CelestialCalendarService.RetrogradeSchedule;
import dev.stararchive.api.application.port.EphemerisPort;
import java.util.List;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class CelestialCalendarController {
    private final CelestialCalendarService calendar;
    private final EphemerisPort ephemeris;

    public CelestialCalendarController(CelestialCalendarService calendar, EphemerisPort ephemeris) {
        this.calendar = calendar;
        this.ephemeris = ephemeris;
    }

    @GetMapping("/api/v1/sky/zodiac-ingresses")
    public ResponseEntity<IngressSchedule> zodiacIngresses(@RequestParam MultiValueMap<String, String> query) {
        var range = RequestJson.calendarDates(query, Set.of("bodies"));
        var bodies = RequestJson.skyBodies(query.get("bodies"), ephemeris.coverage().bodies());
        return success(calendar.zodiacIngresses(range, bodies));
    }

    @GetMapping("/api/v1/sky/retrogrades")
    public ResponseEntity<RetrogradeSchedule> retrogrades(@RequestParam MultiValueMap<String, String> query) {
        return success(calendar.mercuryRetrogrades(RequestJson.calendarDates(query, Set.of())));
    }

    private static <T> ResponseEntity<T> success(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @ExceptionHandler(RequestProblem.class)
    public ResponseEntity<ProblemDetail> invalidRequest(RequestProblem exception) {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, exception.code, exception.getMessage(), List.of());
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, exception.code(), exception.getMessage(), List.of());
    }
}
