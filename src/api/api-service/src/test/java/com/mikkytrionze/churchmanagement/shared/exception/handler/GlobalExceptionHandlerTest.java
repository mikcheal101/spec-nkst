package com.mikkytrionze.churchmanagement.shared.exception.handler;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.KafkaMessagingException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new DummyExceptionController())
                .setControllerAdvice(handler)
                .build();
    }

    @Test
    void shouldHandleDataIntegrityViolation() throws Exception {
        mockMvc.perform(get("/dummy/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.status").value(HttpStatus.CONFLICT.value()));
    }

    @Test
    void shouldMapActiveParentNameUniqueKeyToSubchurchDuplicate() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("integrity constraint violated: uk_church_parent_active_name"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("SUBCHURCH_DUPLICATE", response.getBody().getCode());
        assertEquals("A sub-church with the same name already exists under the selected parent church.",
                response.getBody().getMessage());
    }

    @Test
    void shouldMapLegacyParentNameUniqueKeyToSubchurchDuplicate() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("integrity constraint violated: uk_church_parent_normalized_name"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("SUBCHURCH_DUPLICATE", response.getBody().getCode());
        assertEquals("A sub-church with the same name already exists under the selected parent church.",
                response.getBody().getMessage());
    }

    @Test
    void shouldKeepAssignmentUniqueKeyMappedToAssignmentDuplicate() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("integrity constraint violated: uk_scaa_active_church_assignee"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("ASSIGNMENT_DUPLICATE", response.getBody().getCode());
        assertEquals("Administrator assignment already exists for this user and church scope.",
                response.getBody().getMessage());
    }

    @Test
    void shouldMapRealisticMysqlAssignmentDuplicateMessageToAssignmentDuplicate() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("Duplicate entry '7-42' for key 'uk_scaa_active_church_assignee'"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("ASSIGNMENT_DUPLICATE", response.getBody().getCode());
        assertEquals("Administrator assignment already exists for this user and church scope.",
                response.getBody().getMessage());
    }

    @Test
    void shouldNotMapGenericDuplicateWordToKnownConflictCode() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("Duplicate entry 'x' for key 'unrelated_constraint'"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("CONFLICT", response.getBody().getCode());
        assertEquals("Request conflicts with existing data", response.getBody().getMessage());
    }

    @Test
    void shouldHandleResourceNotFoundException() throws Exception {
        mockMvc.perform(get("/dummy/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Church not found"))
                .andExpect(jsonPath("$.status").value(HttpStatus.NOT_FOUND.value()));
    }

    @Test
    void shouldHandleBadRequestException() throws Exception {
        mockMvc.perform(get("/dummy/bad-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid input"))
                .andExpect(jsonPath("$.status").value(HttpStatus.BAD_REQUEST.value()));
    }

    @Test
    void shouldHandleKafkaMessagingException() throws Exception {
        mockMvc.perform(get("/dummy/kafka-failure"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Messaging service temporarily unavailable. Please try again later."))
                .andExpect(jsonPath("$.status").value(HttpStatus.SERVICE_UNAVAILABLE.value()));
    }

    @Test
    void shouldHandleValidationExceptionWithFieldErrors() throws Exception {
        mockMvc.perform(post("/dummy/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.status").value(HttpStatus.BAD_REQUEST.value()));
    }

    @Test
    void shouldHandleValidationExceptionWithNoFieldErrors() throws Exception {
        MethodParameter parameter = new MethodParameter(
                DummyExceptionController.class.getMethod("validate", ValidationPayload.class), 0);
        BeanPropertyBindingResult bindingResult =
                new BeanPropertyBindingResult(new ValidationPayload(), "validationPayload");
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handleValidationException(exception, new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("VALIDATION_ERROR", response.getBody().getCode());
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.getBody().getStatus());
    }

    @Test
    void shouldHandleIllegalArgumentException() throws Exception {
        String body = mockMvc.perform(get("/dummy/illegal-argument"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Request is malformed"))
                .andExpect(jsonPath("$.status").value(HttpStatus.BAD_REQUEST.value()))
                .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("\"message\":\"illegal\""), "raw exception text must not leak");
    }

    @Test
    void shouldHandleGenericException() throws Exception {
        mockMvc.perform(get("/dummy/generic"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred. Please try again later."))
                .andExpect(jsonPath("$.status").value(HttpStatus.INTERNAL_SERVER_ERROR.value()));
    }

    // T152 (FR-121, TDD red): legacy PATCH/POST /api/v1/profile 409s must carry
    // details.conflictingField (PHONE_* -> phone, EMAIL_* -> email), mirroring
    // the auth conflictDetails safety net; MEMBER_* stays untouched.
    @Test
    void shouldCarryPhoneConflictingFieldForPhoneConflict() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("PHONE_CONFLICT", "phone already exists"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("PHONE_CONFLICT", response.getBody().getCode());
        assertNotNull(response.getBody().getDetails());
        assertEquals("phone", response.getBody().getDetails().get("conflictingField"));
    }

    @Test
    void shouldCarryPhoneConflictingFieldForPhoneAlreadyExists() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("PHONE_ALREADY_EXISTS", "phone already exists"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals("phone", response.getBody().getDetails().get("conflictingField"));
    }

    @Test
    void shouldCarryEmailConflictingFieldForEmailConflict() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("EMAIL_CONFLICT", "email already exists"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals("email", response.getBody().getDetails().get("conflictingField"));
    }

    @Test
    void shouldCarryEmailConflictingFieldForEmailAlreadyExists() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("EMAIL_ALREADY_EXISTS", "email already exists"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals("email", response.getBody().getDetails().get("conflictingField"));
    }

    @Test
    void shouldLeaveMemberCodesWithoutConflictingField() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("MEMBER_PHONE_CONFLICT", "already exists"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNull(response.getBody().getDetails());
    }

    @Test
    void shouldLeaveGenericConflictWithoutDetails() {
        ResponseEntity<ErrorResponse> response = handler.handleConflict(
                new ConflictException("CONFLICT", "Request conflicts with existing data"),
                new org.springframework.mock.web.MockHttpServletRequest());

        assertNotNull(response.getBody());
        assertNull(response.getBody().getDetails());
    }

    @RestController
    @RequestMapping("/dummy")
    static class DummyExceptionController {

        @GetMapping("/conflict")
        public String conflict() {
            throw new DataIntegrityViolationException("generic constraint violation");
        }

        @GetMapping("/not-found")
        public String notFound() {
            throw new ResourceNotFoundException("Church not found");
        }

        @GetMapping("/bad-request")
        public String badRequest() {
            throw new BadRequestException("Invalid input");
        }

        @GetMapping("/kafka-failure")
        public String kafkaFailure() {
            throw new KafkaMessagingException(new RuntimeException("kafka is down"));
        }

        @PostMapping("/validate")
        public String validate(@Valid @RequestBody ValidationPayload payload) {
            return "ok";
        }

        @GetMapping("/illegal-argument")
        public String illegalArgument() {
            throw new IllegalArgumentException("illegal");
        }

        @GetMapping("/generic")
        public String generic() {
            throw new RuntimeException("unexpected");
        }
    }

    static class ValidationPayload {

        @NotBlank(message = "must not be blank")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
