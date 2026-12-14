package com.mikkytrionze.announcement.api.request;

import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.api.validation.KnownRoles;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class CreateAnnouncementRequest {

    @NotBlank(message = "Title is required")
    private String title;

    @NotBlank(message = "Content is required")
    private String content;

    @NotNull(message = "Priority is required")
    private Priority priority;

    @NotEmpty(message = "At least one role must be allowed")
    @KnownRoles
    private List<String> rolesAllowed;

    @NotNull(message = "Expiration date is required")
    @FutureOrPresent(message = "Expiration date must be in the future")
    @JsonDeserialize(using = LenientLocalDateTime.class)
    private LocalDateTime expiresAt;

    private Audience audience;

    private Boolean eligibleStandard;

    public static class LenientLocalDateTime extends ValueDeserializer<LocalDateTime> {

        private static final org.slf4j.Logger LOG =
                org.slf4j.LoggerFactory.getLogger(LenientLocalDateTime.class);
        private static final DateTimeFormatter SPACE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        private static final long EPOCH_MILLIS_LIMIT = 1_000_000_000_000L;

        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
            String text = parser.getString();
            if (text == null || text.isBlank()) {
                return null;
            }
            String value = text.trim();
            try {
                return LocalDateTime.parse(value);
            } catch (DateTimeParseException notLocal) {
                return parseFallback(value);
            }
        }

        private LocalDateTime parseFallback(String value) {
            LocalDateTime result = parseOffset(value);
            if (result != null) {
                return result;
            }
            result = parseSpace(value);
            if (result != null) {
                return result;
            }
            return parseEpoch(value);
        }

        private LocalDateTime parseOffset(String value) {
            try {
                return OffsetDateTime.parse(value).toLocalDateTime();
            } catch (DateTimeParseException notOffset) {
                return null;
            }
        }

        private LocalDateTime parseSpace(String value) {
            try {
                LocalDateTime parsed = LocalDateTime.parse(value, SPACE_FORMAT);
                LOG.warn("Lenient date parse used space format for input: {}", value);
                return parsed;
            } catch (DateTimeParseException notSpace) {
                return null;
            }
        }

        private LocalDateTime parseEpoch(String value) {
            try {
                long epoch = Long.parseLong(value);
                Instant instant = Math.abs(epoch) >= EPOCH_MILLIS_LIMIT
                        ? Instant.ofEpochMilli(epoch)
                        : Instant.ofEpochSecond(epoch);
                LOG.warn("Lenient date parse used epoch format for input: {}", value);
                return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
            } catch (NumberFormatException notEpoch) {
                return null;
            }
        }
    }
}
