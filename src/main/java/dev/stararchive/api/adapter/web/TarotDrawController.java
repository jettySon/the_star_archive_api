package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.draw.TarotDrawService;
import dev.stararchive.api.application.draw.TarotDrawService.DrawView;
import dev.stararchive.api.application.draw.TarotDrawService.Failure;
import dev.stararchive.api.application.draw.TarotDrawService.Rejection;
import java.net.URI;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/draw-sessions")
public final class TarotDrawController {
    private final TarotDrawService draws;

    public TarotDrawController(TarotDrawService draws) {
        this.draws = draws;
    }

    @PostMapping
    public ResponseEntity<DrawView> create() {
        var draw = draws.create();
        return ResponseEntity.created(URI.create("/api/v1/draw-sessions/" + draw.sessionId()))
                .cacheControl(CacheControl.noStore()).body(draw);
    }

    @GetMapping("/{sessionId}")
    public ResponseEntity<DrawView> read(@PathVariable String sessionId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(draws.read(parseId(sessionId)));
    }

    @PutMapping(path = "/{sessionId}/selection", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DrawView> select(@PathVariable String sessionId, @RequestBody JsonNode body) {
        var position = body.path("position");
        if (!body.isObject() || body.size() != 1 || !position.isIntegralNumber() || !position.canConvertToInt()) {
            throw new Rejection(Failure.INVALID_POSITION);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(draws.select(parseId(sessionId), position.intValue()));
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return switch (exception.failure()) {
            case INVALID_POSITION -> invalidPosition();
            case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND", "No active draw session was found.");
            case ALREADY_SELECTED -> error(HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED",
                    "A different position was already selected for this session.");
        };
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableSelection() {
        return invalidPosition();
    }

    private static UUID parseId(String id) {
        if (id.length() == 36) {
            try {
                return UUID.fromString(id);
            } catch (IllegalArgumentException exception) {
                throw new Rejection(Failure.NOT_FOUND);
            }
        }
        throw new Rejection(Failure.NOT_FOUND);
    }

    private static ResponseEntity<ProblemDetail> invalidPosition() {
        return error(HttpStatus.BAD_REQUEST, "INVALID_DRAW_POSITION", "Provide one integer position from 1 to 78.");
    }

    private static ResponseEntity<ProblemDetail> error(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
