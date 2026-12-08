package dev.stararchive.api.adapter.web;

import dev.stararchive.api.application.port.KnowledgeReleasePort;
import dev.stararchive.api.application.port.KnowledgeReleasePort.ReleaseUnavailable;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class SystemController {
    private final KnowledgeReleasePort releases;

    public SystemController(KnowledgeReleasePort releases) {
        this.releases = releases;
    }

    @GetMapping("/api/v1/system/status")
    public ResponseEntity<Map<String, Object>> status() {
        String knowledge = knowledgeStatus();
        String reading = switch (knowledge) {
            case "PUBLISHED_AVAILABLE" -> "AVAILABLE";
            case "UNAVAILABLE" -> "UNAVAILABLE";
            default -> "AWAITING_PUBLISHED_KNOWLEDGE";
        };
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "service", "astral-api",
                        "stage", "SKY_PILOT",
                        "capabilities", Map.of(
                                "astronomy", "PILOT_AVAILABLE",
                                "knowledge", knowledge,
                                "reading", reading,
                                "externalGenerativeAi", "DISABLED")));
    }

    private String knowledgeStatus() {
        try {
            return releases.publishedRelease().isPresent() ? "PUBLISHED_AVAILABLE" : "NOT_LOADED";
        } catch (ReleaseUnavailable exception) {
            return "UNAVAILABLE";
        }
    }
}
