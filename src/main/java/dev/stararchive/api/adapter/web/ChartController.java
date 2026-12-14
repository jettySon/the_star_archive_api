package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.adapter.web.RequestJson.RequestProblem;
import dev.stararchive.api.application.chart.BirthInput;
import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.ChartPreviewService.Rejection;
import dev.stararchive.api.application.chart.ChartPreviewService.TimedPreview;
import dev.stararchive.api.application.chart.TransitService;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.domain.CelestialPosition.Body;
import java.util.List;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class ChartController {
    private static final Set<String> PREVIEW_FIELDS = Set.of("birthDate", "timeZone", "birthTime", "utcOffset", "bodies");
    private static final Set<String> TRANSIT_FIELDS = Set.of("birthDate", "timeZone", "birthTime", "utcOffset", "at");
    private final ChartPreviewService previews;
    private final TransitService transits;
    private final EphemerisPort ephemeris;

    public ChartController(ChartPreviewService previews, TransitService transits, EphemerisPort ephemeris) {
        this.previews = previews;
        this.transits = transits;
        this.ephemeris = ephemeris;
    }

    @PostMapping(path = "/api/v1/charts/preview", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> preview(@RequestBody JsonNode body) {
        var birth = RequestJson.birthInput(body, PREVIEW_FIELDS);
        var bodies = RequestJson.chartBodies(body.path("bodies"), ephemeris);
        var chart = birth.time() == null ? previews.dateOnly(birth.date(), birth.zone(), bodies) : timedPreview(birth, bodies);
        return success(chart);
    }

    @PostMapping(path = "/api/v1/charts/transits", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> transits(@RequestBody JsonNode body) {
        var birth = RequestJson.birthInput(body, TRANSIT_FIELDS);
        if (birth.time() == null) {
            throw new RequestProblem("BIRTH_TIME_REQUIRED", "Provide a birth time to calculate natal transits.");
        }
        var transitAt = ApiTimestamp.parse(body.path("at").textValue()).orElseThrow(
                () -> new RequestProblem("INVALID_TIMESTAMP", ApiTimestamp.INPUT_DESCRIPTION));
        return success(transits.at(timedPreview(birth, Set.copyOf(ephemeris.coverage().bodies())), transitAt));
    }

    private TimedPreview timedPreview(BirthInput birth, Set<Body> bodies) {
        return previews.timed(birth.date().atTime(birth.time()), birth.zone(), birth.offset(), birth.precision(), bodies);
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, exception.code(), exception.getMessage(), exception.validOffsets());
    }

    @ExceptionHandler(RequestProblem.class)
    public ResponseEntity<ProblemDetail> invalidInput(RequestProblem exception) {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, exception.code, exception.getMessage(), List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableBody() {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Provide a valid JSON object.", List.of());
    }

    private static ResponseEntity<?> success(Object preview) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preview);
    }
}
