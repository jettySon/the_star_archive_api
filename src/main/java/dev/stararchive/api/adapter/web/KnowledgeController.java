package dev.stararchive.api.adapter.web;

import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import dev.stararchive.api.domain.KnowledgeContent;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class KnowledgeController {
    private final KnowledgeReleasePort releases;

    public KnowledgeController(KnowledgeReleasePort releases) {
        this.releases = releases;
    }

    @GetMapping("/api/v1/knowledge/release")
    public ResponseEntity<?> release() {
        try {
            var current = releases.publishedRelease();
            if (current.isEmpty()) {
                return error(HttpStatus.NOT_FOUND, "NO_PUBLISHED_KNOWLEDGE", "No published knowledge release is active.");
            }
            var release = current.get();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(new ReleaseResponse(release.version(), release.contentSha256(), release.content()));
        } catch (ReleaseUnavailable exception) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "KNOWLEDGE_UNAVAILABLE", "The selected knowledge release is unavailable.");
        }
    }

    private record ReleaseResponse(String version, String contentSha256, KnowledgeContent content) {}

    private static ResponseEntity<ProblemDetail> error(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
