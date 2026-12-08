package dev.stararchive.api.adapter.web;

import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.application.port.EphemerisPort.Coverage;
import dev.stararchive.api.domain.CelestialPosition;
import dev.stararchive.api.domain.CelestialPosition.Body;
import dev.stararchive.api.domain.LunarPhase.Phase;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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
    private final EphemerisPort ephemeris;

    public SkyController(EphemerisPort ephemeris) {
        this.ephemeris = ephemeris;
    }

    @GetMapping("/api/v1/sky")
    public ResponseEntity<?> sky(@RequestParam MultiValueMap<String, String> query) {
        var at = requestedInstant(query);
        if (at == null) {
            return invalidTimestamp();
        }

        var coverage = ephemeris.coverage();
        if (!coverage.includes(at)) {
            return outsideCoverage(coverage);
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

    @GetMapping("/api/v1/sky/moon-phase")
    public ResponseEntity<?> moonPhase(@RequestParam MultiValueMap<String, String> query) {
        var at = requestedInstant(query);
        if (at == null) {
            return invalidTimestamp();
        }

        var coverage = ephemeris.coverage();
        if (!coverage.includes(at)) {
            return outsideCoverage(coverage);
        }

        var moon = ephemeris.lunarPhaseAt(at);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new MoonPhaseResponse(at, coverage, moon.phase(),
                        moon.phaseLongitudeDeg(), moon.illuminatedFraction()));
    }

    private static Instant requestedInstant(MultiValueMap<String, String> query) {
        var timestamps = query.getOrDefault("at", List.of());
        return timestamps.size() == 1 ? ApiTimestamp.parse(timestamps.getFirst()).orElse(null) : null;
    }

    private static ResponseEntity<ProblemDetail> invalidTimestamp() {
        return badRequest("INVALID_TIMESTAMP", "Provide one timestamp. " + ApiTimestamp.INPUT_DESCRIPTION);
    }

    private static ResponseEntity<ProblemDetail> outsideCoverage(Coverage coverage) {
        return badRequest("TIMESTAMP_OUT_OF_RANGE", "The instant must be on or after %s and before %s."
                .formatted(coverage.fromInclusive(), coverage.toExclusive()));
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

    private record MoonPhaseResponse(Instant at, Coverage coverage, Phase phase,
                                     double phaseLongitudeDeg, double illuminatedFraction) {}
}
