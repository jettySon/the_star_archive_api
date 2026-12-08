package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.ChartPreviewService.Rejection;
import dev.stararchive.api.application.chart.ChartPreviewService.TimePrecision;
import dev.stararchive.api.application.chart.ChartPreviewService.TimedPreview;
import dev.stararchive.api.application.chart.TransitService;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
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
    private static final Set<String> PREVIEW_FIELDS = Set.of("birthDate", "timeZone", "birthTime", "utcOffset");
    private static final Set<String> TRANSIT_FIELDS = Set.of("birthDate", "timeZone", "birthTime", "utcOffset", "at");
    private static final Set<String> REGION_ZONES = Set.copyOf(ZoneId.getAvailableZoneIds());
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern TIME = Pattern.compile("\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,3})?)?");
    private static final Pattern OFFSET = Pattern.compile("Z|[+-]\\d{2}:\\d{2}(?::\\d{2})?");
    private final ChartPreviewService previews;
    private final TransitService transits;

    public ChartController(ChartPreviewService previews, TransitService transits) {
        this.previews = previews;
        this.transits = transits;
    }

    @PostMapping(path = "/api/v1/charts/preview", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> preview(@RequestBody JsonNode body) {
        var birth = birthInput(body, PREVIEW_FIELDS);
        var chart = birth.time() == null ? previews.dateOnly(birth.date(), birth.zone()) : timedPreview(birth);
        return success(chart);
    }

    @PostMapping(path = "/api/v1/charts/transits", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> transits(@RequestBody JsonNode body) {
        var birth = birthInput(body, TRANSIT_FIELDS);
        if (birth.time() == null) {
            throw new RequestProblem("BIRTH_TIME_REQUIRED", "Provide a birth time to calculate natal transits.");
        }
        var transitAt = ApiTimestamp.parse(body.path("at").textValue()).orElseThrow(
                () -> new RequestProblem("INVALID_TIMESTAMP", ApiTimestamp.INPUT_DESCRIPTION));
        return success(transits.at(timedPreview(birth), transitAt));
    }

    private TimedPreview timedPreview(BirthInput birth) {
        return previews.timed(birth.date().atTime(birth.time()), birth.zone(), birth.offset(), birth.precision());
    }

    private static BirthInput birthInput(JsonNode body, Set<String> allowedFields) {
        if (!body.isObject()) {
            throw new RequestProblem("INVALID_REQUEST", "Provide a JSON object.");
        }
        var fields = body.fieldNames();
        while (fields.hasNext()) {
            if (!allowedFields.contains(fields.next())) {
                throw new RequestProblem("INVALID_REQUEST", "The request contains an unsupported field.");
            }
        }

        JsonNode dateField = body.path("birthDate");
        if (!dateField.isTextual() || !DATE.matcher(dateField.textValue()).matches()) {
            throw invalidDate();
        }
        LocalDate birthDate;
        try {
            birthDate = LocalDate.parse(dateField.textValue());
        } catch (DateTimeException exception) {
            throw invalidDate();
        }

        JsonNode zoneField = body.path("timeZone");
        if (!zoneField.isTextual() || !REGION_ZONES.contains(zoneField.textValue())) {
            throw new RequestProblem("INVALID_TIME_ZONE", "Use a supported IANA time zone identifier.");
        }
        ZoneId zone = ZoneId.of(zoneField.textValue());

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

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return badRequest(exception.code(), exception.getMessage(), exception.validOffsets());
    }

    @ExceptionHandler(RequestProblem.class)
    public ResponseEntity<ProblemDetail> invalidInput(RequestProblem exception) {
        return badRequest(exception.code, exception.getMessage(), List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableBody() {
        return badRequest("INVALID_REQUEST", "Provide a valid JSON object.", List.of());
    }

    private static boolean absent(JsonNode field) {
        return field.isMissingNode() || field.isNull();
    }

    private static ResponseEntity<?> success(Object preview) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preview);
    }

    private static RequestProblem invalidDate() {
        return new RequestProblem("INVALID_BIRTH_DATE", "Use a valid date in YYYY-MM-DD format.");
    }

    private static RequestProblem invalidTime() {
        return new RequestProblem("INVALID_BIRTH_TIME", "Use a local time in HH:mm or HH:mm:ss format, "
                + "with up to three fractional digits when seconds are present.");
    }

    private static RequestProblem invalidOffset() {
        return new RequestProblem("INVALID_UTC_OFFSET", "Use Z or a UTC offset in ±HH:mm or ±HH:mm:ss format.");
    }

    private static ResponseEntity<ProblemDetail> badRequest(String code, String detail, List<ZoneOffset> validOffsets) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setProperty("code", code);
        if (!validOffsets.isEmpty()) {
            problem.setProperty("validOffsets", validOffsets.stream().map(ZoneOffset::getId).toList());
        }
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private record BirthInput(LocalDate date, ZoneId zone, LocalTime time, ZoneOffset offset, TimePrecision precision) {}

    private static final class RequestProblem extends RuntimeException {
        private final String code;

        private RequestProblem(String code, String detail) {
            super(detail);
            this.code = code;
        }
    }
}
