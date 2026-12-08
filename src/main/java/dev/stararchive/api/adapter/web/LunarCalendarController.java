package dev.stararchive.api.adapter.web;

import dev.stararchive.api.adapter.web.RequestJson.RequestProblem;
import dev.stararchive.api.application.calendar.CalendarDates.Rejection;
import dev.stararchive.api.application.calendar.LunarCalendarService;
import dev.stararchive.api.application.calendar.LunarCalendarService.MoonPhaseCalendar;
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
public final class LunarCalendarController {
    private final LunarCalendarService calendar;

    public LunarCalendarController(LunarCalendarService calendar) {
        this.calendar = calendar;
    }

    @GetMapping("/api/v1/sky/moon-phases")
    public ResponseEntity<MoonPhaseCalendar> moonPhases(@RequestParam MultiValueMap<String, String> query) {
        var dates = RequestJson.calendarDates(query, Set.of());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(calendar.schedule(dates.startDate(), dates.endDate(), dates.zone()));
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
