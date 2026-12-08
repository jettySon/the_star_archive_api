package dev.stararchive.api.adapter.web;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class SkyController {
    private static final Pattern TIMESTAMP = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,3})?(?:Z|[+-]\\d{2}:\\d{2})");
    private final EphemerisPort ephemeris;

    public SkyController(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    @GetMapping("/api/v1/sky")
    public ResponseEntity<?> sky(@RequestParam MultiValueMap<String, String> query) {
        var timestamps = query.getOrDefault("at", List.of());
        if (timestamps.size() != 1 || !TIMESTAMP.matcher(timestamps.getFirst()).matches()) {
            return invalidTimestamp();
        }

        Instant at;
        try {
            at = OffsetDateTime.parse(timestamps.getFirst()).toInstant();
        } catch (DateTimeParseException exception) {
            return invalidTimestamp();
        }

        var coverage = ephemeris.coverage();
        if (!coverage.includes(at)) {
            return badRequest("TIMESTAMP_OUT_OF_RANGE",
                    "The instant must be on or after %s and before %s."
                            .formatted(coverage.fromInclusive(), coverage.toExclusive()));
        }

        Set<Body> bodies = EnumSet.noneOf(Body.class);
        if (!query.containsKey("bodies")) {
            bodies.addAll(coverage.bodies());
        } else {
            for (String value : query.get("bodies")) {
                Body body = coverage.bodies().stream()
                        .filter(supported -> supported.name().equals(value))
                        .findFirst().orElse(null);
                if (body == null) {
                    return badRequest("UNSUPPORTED_BODY", "Use a supported body ID in each bodies parameter.");
                }
                if (!bodies.add(body)) {
                    return badRequest("DUPLICATE_BODY", "Each body ID may appear once.");
                }
            }
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new SkyResponse(at, coverage, ephemeris.positionsAt(at, bodies)));
    }

    private static ResponseEntity<ProblemDetail> invalidTimestamp() {
        return badRequest("INVALID_TIMESTAMP", "Provide one ISO 8601 timestamp with seconds, "
                + "an explicit UTC offset, and at most three fractional digits.");
    }

    private static ResponseEntity<ProblemDetail> badRequest(String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setProperty("code", code);
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private record SkyResponse(Instant at, Coverage coverage, List<CelestialPosition> positions) {}
}
