package dev.stararchive.api.adapter.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Pattern;

final class ApiTimestamp {
    static final String INPUT_DESCRIPTION = "Use an ISO 8601 timestamp with seconds, an explicit UTC offset, "
            + "and at most three fractional digits.";
    private static final Pattern FORMAT = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,3})?(?:Z|[+-]\\d{2}:\\d{2})");

    private ApiTimestamp() {}

    static Optional<Instant> parse(String timestamp) {
        if (timestamp == null || !FORMAT.matcher(timestamp).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(OffsetDateTime.parse(timestamp).toInstant());
        } catch (DateTimeParseException exception) {
            return Optional.empty();
        }
    }
}
