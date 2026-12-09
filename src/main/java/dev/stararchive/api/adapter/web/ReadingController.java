package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.adapter.web.RequestJson.RequestProblem;
import dev.stararchive.api.application.chart.ChartPreviewService;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import dev.stararchive.api.application.reading.ReadingRequest;
import dev.stararchive.api.application.reading.ReadingService;
import dev.stararchive.api.application.reading.ReadingService.Rejection;
import dev.stararchive.api.application.reading.ReadingSnapshot;
import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.application.reading.ThreeCardReadingService;
import dev.stararchive.api.application.reading.ThreeCardReadingSnapshot;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public final class ReadingController {
    private static final Set<String> FIELDS = Set.of("requestId", "drawSessionId", "at", "question", "topic", "birth");
    private static final Set<String> BIRTH_FIELDS = Set.of("birthDate", "birthTime", "timeZone", "utcOffset");
    private static final int MAX_QUESTION_CHARACTERS = 500;
    private final ReadingService readings;
    private final ThreeCardReadingService spreadReadings;

    public ReadingController(ReadingService readings, ThreeCardReadingService spreadReadings) {
        this.readings = readings;
        this.spreadReadings = spreadReadings;
    }

    @PostMapping(path = "/readings", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReadingSnapshot> create(@RequestBody JsonNode body) {
        return success(readings.create(request(body)));
    }

    @GetMapping("/readings/{readingId}")
    public ResponseEntity<ReadingSnapshot> read(@PathVariable String readingId) {
        return success(readings.read(uuid(readingId, "INVALID_READING_ID")));
    }

    @PostMapping(path = "/three-card-readings", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ThreeCardReadingSnapshot> createSpread(@RequestBody JsonNode body) {
        return success(spreadReadings.create(request(body)));
    }

    @GetMapping("/three-card-readings/{readingId}")
    public ResponseEntity<ThreeCardReadingSnapshot> readSpread(@PathVariable String readingId) {
        return success(spreadReadings.read(uuid(readingId, "INVALID_READING_ID")));
    }

    private static ReadingRequest request(JsonNode body) {
        RequestJson.requireFields(body, FIELDS);
        var requestId = uuid(body.path("requestId").textValue(), "INVALID_READING_ID");
        var drawSessionId = uuid(body.path("drawSessionId").textValue(), "INVALID_DRAW_SESSION_ID");
        var at = ApiTimestamp.parse(body.path("at").textValue()).orElseThrow(
                () -> new RequestProblem("INVALID_TIMESTAMP", ApiTimestamp.INPUT_DESCRIPTION));
        var birthField = body.path("birth");
        var birth = RequestJson.absent(birthField) ? null : RequestJson.birthInput(birthField, BIRTH_FIELDS);
        return new ReadingRequest(requestId, drawSessionId, at,
                question(body.path("question")), topic(body.path("topic")), birth);
    }

    private static String question(JsonNode field) {
        if (RequestJson.absent(field)) {
            return "";
        }
        if (!field.isTextual() || field.textValue().codePointCount(0, field.textValue().length()) > MAX_QUESTION_CHARACTERS) {
            throw new RequestProblem("INVALID_QUESTION", "Use a question of at most 500 characters.");
        }
        return field.textValue().strip();
    }

    static ReadingTopic topic(JsonNode field) {
        if (RequestJson.absent(field)) {
            return null;
        }
        if (field.isTextual()) {
            try {
                return ReadingTopic.valueOf(field.textValue());
            } catch (IllegalArgumentException exception) {
                throw new RequestProblem("INVALID_TOPIC", "Use a supported reading topic.");
            }
        }
        throw new RequestProblem("INVALID_TOPIC", "Use a supported reading topic.");
    }

    static UUID uuid(String value, String error) {
        if (value != null && value.length() == 36) {
            try {
                return UUID.fromString(value);
            } catch (IllegalArgumentException exception) {
                throw new RequestProblem(error, "Provide a UUID.");
            }
        }
        throw new RequestProblem(error, "Provide a UUID.");
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> engineRejected(Rejection exception) {
        return readingProblem(exception);
    }

    static ResponseEntity<ProblemDetail> readingProblem(Rejection exception) {
        return switch (exception.failure()) {
            case READING_NOT_FOUND -> error(HttpStatus.NOT_FOUND, "READING_NOT_FOUND", "No active reading was found.");
            case DRAW_SESSION_NOT_FOUND -> missingDraw();
            case DRAW_SELECTION_REQUIRED -> error(HttpStatus.CONFLICT, "DRAW_SELECTION_REQUIRED", "Confirm a tarot position first.");
            case NO_PUBLISHED_KNOWLEDGE -> error(HttpStatus.SERVICE_UNAVAILABLE, "NO_PUBLISHED_KNOWLEDGE",
                    "No published knowledge release is active.");
            case READING_OUTSIDE_EPHEMERIS_COVERAGE -> error(HttpStatus.BAD_REQUEST, "READING_OUTSIDE_EPHEMERIS_COVERAGE",
                    "The reading reference instant must fit inside ephemeris coverage.");
            case READING_REQUEST_CONFLICT -> error(HttpStatus.CONFLICT, "READING_REQUEST_CONFLICT",
                    "The request ID already has a reading for different input.");
        };
    }

    @ExceptionHandler(TarotDrawService.Rejection.class)
    public ResponseEntity<ProblemDetail> drawRejected() {
        return missingDraw();
    }

    @ExceptionHandler(ChartPreviewService.Rejection.class)
    public ResponseEntity<ProblemDetail> chartRejected(ChartPreviewService.Rejection exception) {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, exception.code(), exception.getMessage(), exception.validOffsets());
    }

    @ExceptionHandler(ReleaseUnavailable.class)
    public ResponseEntity<ProblemDetail> knowledgeUnavailable() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "KNOWLEDGE_UNAVAILABLE", "The active knowledge release is unavailable.");
    }

    @ExceptionHandler(RequestProblem.class)
    public ResponseEntity<ProblemDetail> invalidInput(RequestProblem exception) {
        return error(HttpStatus.BAD_REQUEST, exception.code, exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableBody() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Provide a valid JSON object.");
    }

    private static <T> ResponseEntity<T> success(T snapshot) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(snapshot);
    }

    private static ResponseEntity<ProblemDetail> missingDraw() {
        return error(HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND", "No active draw session was found.");
    }

    private static ResponseEntity<ProblemDetail> error(HttpStatus status, String code, String detail) {
        return RequestJson.problem(status, code, detail, List.of());
    }
}
