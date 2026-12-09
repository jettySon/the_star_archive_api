package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.adapter.web.RequestJson.RequestProblem;
import dev.stararchive.api.application.draw.FortuneDrawService;
import dev.stararchive.api.application.draw.FortuneDrawService.DrawView;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import dev.stararchive.api.application.reading.FortuneReadingRequest;
import dev.stararchive.api.application.reading.FortuneReadingRequest.Natal;
import dev.stararchive.api.application.reading.FortuneReadingService;
import dev.stararchive.api.application.reading.FortuneReadingService.InvalidNatalEvidence;
import dev.stararchive.api.application.reading.FortuneReadingSnapshot;
import dev.stararchive.api.application.reading.ReadingService;
import dev.stararchive.api.application.reading.ReadingTopic;
import dev.stararchive.api.domain.FortuneType;
import dev.stararchive.api.domain.ZodiacMotion.Sign;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class FortuneController {
    private static final String DRAWS = "/api/v1/fortune-draw-sessions";
    private static final String READINGS = "/api/v1/fortune-readings";
    private static final Set<String> DRAW_FIELDS = Set.of("fortuneType");
    private static final Set<String> SELECTION_FIELDS = Set.of("positions");
    private static final Set<String> READING_FIELDS = Set.of("requestId", "drawSessionId", "at", "topic", "natal");
    private static final Set<String> NATAL_FIELDS = Set.of("sunSign", "moonSign", "moonLongitudeDeg");

    private final FortuneDrawService draws;
    private final FortuneReadingService readings;

    public FortuneController(FortuneDrawService draws, FortuneReadingService readings) {
        this.draws = draws;
        this.readings = readings;
    }

    @PostMapping(path = DRAWS, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DrawView> createDraw(@RequestBody JsonNode body, HttpServletRequest http) {
        rejectQuery(http);
        RequestJson.requireFields(body, DRAW_FIELDS);
        var type = parseEnum(body.path("fortuneType"), FortuneType.class,
                "INVALID_FORTUNE_TYPE", "Use a supported fortune type.");
        var draw = draws.create(type);
        return ResponseEntity.created(URI.create(DRAWS + "/" + draw.sessionId()))
                .cacheControl(CacheControl.noStore()).body(draw);
    }

    @GetMapping(DRAWS + "/{sessionId}")
    public ResponseEntity<DrawView> readDraw(@PathVariable String sessionId, HttpServletRequest http) {
        rejectQuery(http);
        return success(draws.read(ReadingController.uuid(sessionId, "INVALID_DRAW_SESSION_ID")));
    }

    @PutMapping(path = DRAWS + "/{sessionId}/selection", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DrawView> select(@PathVariable String sessionId, @RequestBody JsonNode body,
                                           HttpServletRequest http) {
        rejectQuery(http);
        RequestJson.requireFields(body, SELECTION_FIELDS);
        var values = body.path("positions");
        if (!values.isArray() || values.isEmpty() || values.size() > 5) {
            throw new TarotDrawService.Rejection(TarotDrawService.Failure.INVALID_POSITION);
        }
        var positions = new ArrayList<Integer>(values.size());
        for (var value : values) {
            if (!value.isIntegralNumber() || !value.canConvertToInt()) {
                throw new TarotDrawService.Rejection(TarotDrawService.Failure.INVALID_POSITION);
            }
            positions.add(value.intValue());
        }
        return success(draws.select(ReadingController.uuid(sessionId, "INVALID_DRAW_SESSION_ID"), positions));
    }

    @PostMapping(path = READINGS, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FortuneReadingSnapshot> createReading(@RequestBody JsonNode body, HttpServletRequest http) {
        rejectQuery(http);
        RequestJson.requireFields(body, READING_FIELDS);
        var requestId = ReadingController.uuid(body.path("requestId").textValue(), "INVALID_READING_ID");
        var drawId = ReadingController.uuid(body.path("drawSessionId").textValue(), "INVALID_DRAW_SESSION_ID");
        var atField = body.path("at");
        var at = RequestJson.absent(atField) ? null : ApiTimestamp.parse(atField.textValue()).orElseThrow(
                () -> new RequestProblem("INVALID_TIMESTAMP", ApiTimestamp.INPUT_DESCRIPTION));
        var topic = ReadingController.topic(body.path("topic"));
        return success(readings.create(new FortuneReadingRequest(requestId, drawId, at,
                topic == null ? ReadingTopic.GENERAL : topic, natal(body.path("natal")))));
    }

    @GetMapping(READINGS + "/{readingId}")
    public ResponseEntity<FortuneReadingSnapshot> readReading(@PathVariable String readingId, HttpServletRequest http) {
        rejectQuery(http);
        return success(readings.read(ReadingController.uuid(readingId, "INVALID_READING_ID")));
    }

    private static Natal natal(JsonNode body) {
        RequestJson.requireFields(body, NATAL_FIELDS);
        var sun = parseEnum(body.path("sunSign"), Sign.class, "INVALID_NATAL_EVIDENCE", "Provide a valid sunSign.");
        var signField = body.path("moonSign");
        var longitudeField = body.path("moonLongitudeDeg");
        var moon = RequestJson.absent(signField) ? null
                : parseEnum(signField, Sign.class, "INVALID_NATAL_EVIDENCE", "Provide a valid moonSign.");
        Double longitude = null;
        if (!RequestJson.absent(longitudeField)) {
            if (!longitudeField.isNumber()) {
                throw new InvalidNatalEvidence();
            }
            longitude = longitudeField.doubleValue();
        }
        try {
            return new Natal(sun, moon, longitude);
        } catch (IllegalArgumentException exception) {
            throw new InvalidNatalEvidence();
        }
    }

    private static <T extends Enum<T>> T parseEnum(JsonNode field, Class<T> type, String code, String message) {
        if (field.isTextual()) {
            try {
                return Enum.valueOf(type, field.textValue());
            } catch (IllegalArgumentException exception) {
                throw new RequestProblem(code, message);
            }
        }
        throw new RequestProblem(code, message);
    }

    private static void rejectQuery(HttpServletRequest request) {
        if (request.getQueryString() != null) {
            throw new RequestProblem("INVALID_REQUEST", "Fortune endpoints do not accept query parameters.");
        }
    }

    @ExceptionHandler(TarotDrawService.Rejection.class)
    ResponseEntity<ProblemDetail> drawRejected(TarotDrawService.Rejection exception) {
        return switch (exception.failure()) {
            case INVALID_POSITION -> error(HttpStatus.BAD_REQUEST, "INVALID_SPREAD_POSITIONS",
                    "Provide the required count of distinct integer positions from 1 to 78.");
            case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND", "No active fortune draw session was found.");
            case ALREADY_SELECTED -> error(HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED",
                    "This session already has an ordered selection.");
        };
    }

    @ExceptionHandler(ReadingService.Rejection.class)
    ResponseEntity<ProblemDetail> readingRejected(ReadingService.Rejection exception) {
        return ReadingController.readingProblem(exception);
    }

    @ExceptionHandler(ReleaseUnavailable.class)
    ResponseEntity<ProblemDetail> knowledgeUnavailable() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "KNOWLEDGE_UNAVAILABLE", "The active knowledge release is unavailable.");
    }

    @ExceptionHandler(InvalidNatalEvidence.class)
    ResponseEntity<ProblemDetail> invalidNatal() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_NATAL_EVIDENCE",
                "Omit an unavailable natal Moon. Use moonLongitudeDeg in [0, 360) for DAILY or moonSign for other types.");
    }

    @ExceptionHandler(RequestProblem.class)
    ResponseEntity<ProblemDetail> invalidInput(RequestProblem exception) {
        return error(HttpStatus.BAD_REQUEST, exception.code, exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> unreadableBody() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Provide a valid JSON object.");
    }

    private static <T> ResponseEntity<T> success(T response) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    private static ResponseEntity<ProblemDetail> error(HttpStatus status, String code, String detail) {
        return RequestJson.problem(status, code, detail, List.of());
    }
}
