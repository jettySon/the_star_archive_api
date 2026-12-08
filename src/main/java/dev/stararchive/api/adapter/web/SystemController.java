package dev.stararchive.api.adapter.web;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class SystemController {
    @GetMapping("/api/v1/system/status")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "service", "astral-api",
                        "stage", "ENVIRONMENT_ONLY",
                        "capabilities", Map.of(
                                "astronomy", "NOT_CONFIGURED",
                                "knowledge", "NOT_LOADED",
                                "reading", "NOT_IMPLEMENTED",
                                "externalGenerativeAi", "DISABLED")));
    }
}
