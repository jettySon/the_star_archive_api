package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.calendar.CalendarDates;
import dev.stararchive.api.application.chart.BirthInput;
import dev.stararchive.api.application.chart.ChartPreviewService.TimePrecision;
import dev.stararchive.api.application.port.EphemerisPort;
import dev.stararchive.api.domain.CelestialPosition.Body;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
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

final class RequestJson {
    private static final Set<String> CALENDAR_DATES = Set.of("startDate", "endDate", "timeZone");
    private static final Set<String> REGION_ZONES = Set.copyOf(ZoneId.getAvailableZoneIds());
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern TIME = Pattern.compile("\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,3})?)?");
    private static final Pattern OFFSET = Pattern.compile("Z|[+-]\\d{2}:\\d{2}(?::\\d{2})?");

    private RequestJson() {}

    static void requireFields(JsonNode body, Set<String> allowedFields) {
        if (!body.isObject()) {
            throw new RequestProblem("INVALID_REQUEST", "Provide a JSON object.");
        }
        var fields = body.fieldNames();
        while (fields.hasNext()) {
            if (!allowedFields.contains(fields.next())) {
                throw new RequestProblem("INVALID_REQUEST", "The request contains an unsupported field.");
            }
        }
    }

    static BirthInput birthInput(JsonNode body, Set<String> allowedFields) {
        requireFields(body, allowedFields);
        LocalDate birthDate = localDate(body.path("birthDate").textValue(), "INVALID_BIRTH_DATE");
        ZoneId zone = regionZone(body.path("timeZone").textValue());

        JsonNode timeField = body.path("birthTime");
        JsonNode offsetField = body.path("utcOffset");
        if (absent(timeField)) {
            if (!absent(offsetField)) {
                throw new RequestProblem("UTC_OFFSET_REQUIRES_BIRTH_TIME", "Provide a local time to select an offset.");
            }
            return new BirthInput(birthDate, zone, null, null, null);
        }
        if (!timeField.isTextual() || !TIME.matcher(timeField.textValue()).matches()) {
            throw invalidTime();
        }
        String time = timeField.textValue();
        LocalTime birthTime;
        try {
            birthTime = LocalTime.parse(time);
        } catch (DateTimeException exception) {
            throw invalidTime();
        }

        var precision = switch (time.length()) {
            case 5 -> TimePrecision.MINUTE;
            case 8 -> TimePrecision.SECOND;
            default -> TimePrecision.FRACTIONAL_SECOND;
        };
        return new BirthInput(birthDate, zone, birthTime, parseOffset(offsetField), precision);
    }

    private static ZoneOffset parseOffset(JsonNode field) {
        if (absent(field)) {
            return null;
        }
        if (!field.isTextual() || !OFFSET.matcher(field.textValue()).matches()) {
            throw invalidOffset();
        }
        try {
            return ZoneOffset.of(field.textValue());
        } catch (DateTimeException exception) {
            throw invalidOffset();
        }
    }

    static boolean absent(JsonNode field) {
        return field.isMissingNode() || field.isNull();
    }

    static LocalDate localDate(String value, String errorCode) {
        String detail = "Use a valid date in YYYY-MM-DD format.";
        if (value == null || !DATE.matcher(value).matches()) {
            throw new RequestProblem(errorCode, detail);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException exception) {
            throw new RequestProblem(errorCode, detail);
        }
    }

    static CalendarDates calendarDates(MultiValueMap<String, String> query, Set<String> extraParameters) {
        if (query.keySet().stream().anyMatch(key -> !CALENDAR_DATES.contains(key) && !extraParameters.contains(key))
                || CALENDAR_DATES.stream().anyMatch(key -> query.containsKey(key) && query.get(key).size() != 1)) {
            throw new RequestProblem("INVALID_REQUEST", "Use each supported date and time zone parameter at most once.");
        }
        var startDate = localDate(query.getFirst("startDate"), "INVALID_DATE");
        var endDate = localDate(query.getFirst("endDate"), "INVALID_DATE");
        var zone = regionZone(query.containsKey("timeZone") ? query.getFirst("timeZone") : "UTC");
        return new CalendarDates(startDate, endDate, zone);
    }

    static Set<Body> positionBodies(List<String> requested, EphemerisPort ephemeris) {
        return requested == null ? Set.copyOf(ephemeris.coverage().bodies())
                : skyBodies(requested, ephemeris.positionCoverage().bodies());
    }

    static Set<Body> chartBodies(JsonNode field, EphemerisPort ephemeris) {
        if (field.isMissingNode()) {
            return positionBodies(null, ephemeris);
        }
        if (!field.isArray() || field.isEmpty()) {
            throw invalidBodies();
        }
        var requested = new ArrayList<String>();
        for (var value : field) {
            if (!value.isTextual()) {
                throw invalidBodies();
            }
            requested.add(value.textValue());
        }
        return positionBodies(requested, ephemeris);
    }

    private static RequestProblem invalidBodies() {
        return new RequestProblem("INVALID_BODIES", "Provide a nonempty array of body IDs.");
    }

    static Set<Body> skyBodies(List<String> requested, List<Body> supported) {
        if (requested == null) {
            return Set.copyOf(supported);
        }
        Set<Body> bodies = EnumSet.noneOf(Body.class);
        for (String value : requested) {
            var body = supported.stream().filter(candidate -> candidate.name().equals(value)).findFirst();
            if (body.isEmpty()) {
                throw new RequestProblem("UNSUPPORTED_BODY", "Use a supported body ID in each bodies parameter.");
            }
            if (!bodies.add(body.get())) {
                throw new RequestProblem("DUPLICATE_BODY", "Each body ID may appear once.");
            }
        }
        return bodies;
    }

    static ZoneId regionZone(String value) {
        if (value == null || !REGION_ZONES.contains(value)) {
            throw new RequestProblem("INVALID_TIME_ZONE", "Use a supported IANA time zone identifier.");
        }
        return ZoneId.of(value);
    }

    private static RequestProblem invalidTime() {
        return new RequestProblem("INVALID_BIRTH_TIME", "Use a local time in HH:mm or HH:mm:ss format, "
                + "with up to three fractional digits when seconds are present.");
    }

    private static RequestProblem invalidOffset() {
        return new RequestProblem("INVALID_UTC_OFFSET", "Use Z or a UTC offset in ±HH:mm or ±HH:mm:ss format.");
    }

    static ResponseEntity<ProblemDetail> problem(HttpStatus status, String code, String detail,
                                                List<ZoneOffset> validOffsets) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        if (!validOffsets.isEmpty()) {
            problem.setProperty("validOffsets", validOffsets.stream().map(ZoneOffset::getId).toList());
        }
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    static final class RequestProblem extends RuntimeException {
        final String code;

        RequestProblem(String code, String detail) {
            super(detail);
            this.code = code;
        }
    }
}
