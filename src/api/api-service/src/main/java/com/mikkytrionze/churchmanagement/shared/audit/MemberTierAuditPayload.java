package com.mikkytrionze.churchmanagement.shared.audit;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Jackson-serialized tier audit payload. No code builds audit JSON by string
 * concatenation. The payload carries no secrets, tokens, or credentials.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MemberTierAuditPayload {

    private String eventId;
    private String eventType;
    private String actorId;
    private String actorRole;
    private String actorScope;
    private String churchId;
    private String targetMemberId;
    private String beforeTier;
    private String afterTier;
    private String correlationId;
    private Instant timestamp;

    /**
     * Serializes this payload with the approved JSON serializer.
     */
    public String toJson() {
        try {
            ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
            mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
            return mapper.writeValueAsString(this);
        } catch (Exception serialization) {
            throw new IllegalStateException("Unable to serialize tier audit payload", serialization);
        }
    }
}
