package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.chart.ChartPreviewService.Rejection;
import dev.stararchive.api.application.chart.ChartPreviewService.TimePrecision;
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
public final class ChartPreviewController {
    private static final Set<String> FIELDS = Set.of("birthDate", "timeZone", "birthTime", "utcOffset");
    private static final Set<String> REGION_ZONES = Set.copyOf(ZoneId.getAvailableZoneIds());
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern TIME = Pattern.compile("\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,3})?)?");
    private static final Pattern OFFSET = Pattern.compile("Z|[+-]\\d{2}:\\d{2}(?::\\d{2})?");
    private final ChartPreviewService previews;

    public ChartPreviewController(ChartPreviewService previews) {
        this.previews = previews;
    }

    @PostMapping(path = "/api/v1/charts/preview", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> preview(@RequestBody JsonNode body) {
        if (!body.isObject()) {
            return badRequest("INVALID_REQUEST", "Provide a JSON object.", List.of());
        }
        var fields = body.fieldNames();
        while (fields.hasNext()) {
            if (!FIELDS.contains(fields.next())) {
                return badRequest("INVALID_REQUEST", "The request contains an unsupported field.", List.of());
            }
        }

        JsonNode dateField = body.path("birthDate");
        if (!dateField.isTextual() || !DATE.matcher(dateField.textValue()).matches()) {
            return invalidDate();
        }
        LocalDate birthDate;
        try {
            birthDate = LocalDate.parse(dateField.textValue());
        } catch (DateTimeException exception) {
            return invalidDate();
        }

        JsonNode zoneField = body.path("timeZone");
        if (!zoneField.isTextual() || !REGION_ZONES.contains(zoneField.textValue())) {
            return badRequest("INVALID_TIME_ZONE", "Use a supported IANA time zone identifier.", List.of());
        }
        ZoneId zone = ZoneId.of(zoneField.textValue());

        JsonNode timeField = body.path("birthTime");
        JsonNode offsetField = body.path("utcOffset");
        if (absent(timeField)) {
            if (!absent(offsetField)) {
                return badRequest("UTC_OFFSET_REQUIRES_BIRTH_TIME", "Provide a local time to select an offset.", List.of());
            }
            return success(previews.dateOnly(birthDate, zone));
        }
        if (!timeField.isTextual() || !TIME.matcher(timeField.textValue()).matches()) {
            return invalidTime();
        }
        String time = timeField.textValue();
        LocalTime birthTime;
        try {
            birthTime = LocalTime.parse(time);
        } catch (DateTimeException exception) {
            return invalidTime();
        }

        ZoneOffset offset = null;
        if (!absent(offsetField)) {
            if (!offsetField.isTextual() || !OFFSET.matcher(offsetField.textValue()).matches()) {
                return invalidOffset();
            }
            try {
                offset = ZoneOffset.of(offsetField.textValue());
            } catch (DateTimeException exception) {
                return invalidOffset();
            }
        }

        var precision = switch (time.length()) {
            case 5 -> TimePrecision.MINUTE;
            case 8 -> TimePrecision.SECOND;
            default -> TimePrecision.FRACTIONAL_SECOND;
        };
        return success(previews.timed(birthDate.atTime(birthTime), zone, offset, precision));
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return badRequest(exception.code(), exception.getMessage(), exception.validOffsets());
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

    private static ResponseEntity<ProblemDetail> invalidDate() {
        return badRequest("INVALID_BIRTH_DATE", "Use a valid date in YYYY-MM-DD format.", List.of());
    }

    private static ResponseEntity<ProblemDetail> invalidTime() {
        return badRequest("INVALID_BIRTH_TIME", "Use a local time in HH:mm or HH:mm:ss format, "
                + "with up to three fractional digits when seconds are present.", List.of());
    }

    private static ResponseEntity<ProblemDetail> invalidOffset() {
        return badRequest("INVALID_UTC_OFFSET", "Use Z or a UTC offset in ±HH:mm or ±HH:mm:ss format.", List.of());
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
}
