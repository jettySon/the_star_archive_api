package dev.stararchive.api.adapter.web;

import com.fasterxml.jackson.databind.JsonNode;
import dev.stararchive.api.application.draw.TarotDrawService.Failure;
import dev.stararchive.api.application.draw.TarotDrawService.Rejection;
import dev.stararchive.api.application.draw.ThreeCardDrawService;
import dev.stararchive.api.application.draw.ThreeCardDrawService.DrawView;
import dev.stararchive.api.domain.ThreeCardDrawSession;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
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
@RequestMapping(ThreeCardDrawController.PATH)
public final class ThreeCardDrawController {
    static final String PATH = "/api/v1/three-card-draw-sessions";

    private final ThreeCardDrawService draws;

    public ThreeCardDrawController(ThreeCardDrawService draws) {
        this.draws = draws;
    }

    @PostMapping
    public ResponseEntity<DrawView> create() {
        var draw = draws.create();
        return ResponseEntity.created(URI.create(PATH + "/" + draw.sessionId()))
                .cacheControl(CacheControl.noStore()).body(draw);
    }

    @GetMapping("/{sessionId}")
    public ResponseEntity<DrawView> read(@PathVariable String sessionId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(draws.read(parseId(sessionId)));
    }

    @PutMapping(path = "/{sessionId}/selection", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DrawView> select(@PathVariable String sessionId, @RequestBody JsonNode body) {
        var positions = body.path("positions");
        if (!body.isObject() || body.size() != 1 || !positions.isArray()
                || positions.size() != ThreeCardDrawSession.CARD_COUNT) {
            throw new Rejection(Failure.INVALID_POSITION);
        }
        var selected = new ArrayList<Integer>(ThreeCardDrawSession.CARD_COUNT);
        for (var position : positions) {
            if (!position.isIntegralNumber() || !position.canConvertToInt()) {
                throw new Rejection(Failure.INVALID_POSITION);
            }
            selected.add(position.intValue());
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(draws.select(parseId(sessionId), selected));
    }

    @ExceptionHandler(Rejection.class)
    public ResponseEntity<ProblemDetail> rejected(Rejection exception) {
        return switch (exception.failure()) {
            case INVALID_POSITION -> invalidSelection();
            case NOT_FOUND -> RequestJson.problem(HttpStatus.NOT_FOUND, "DRAW_SESSION_NOT_FOUND",
                    "No active three-card draw session was found.", List.of());
            case ALREADY_SELECTED -> RequestJson.problem(HttpStatus.CONFLICT, "DRAW_ALREADY_SELECTED",
                    "This session already has an ordered three-card selection.", List.of());
        };
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableSelection() {
        return invalidSelection();
    }

    private static ResponseEntity<ProblemDetail> invalidSelection() {
        return RequestJson.problem(HttpStatus.BAD_REQUEST, "INVALID_SPREAD_POSITIONS",
                "Provide exactly three distinct integer positions from 1 to 78.", List.of());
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
}
