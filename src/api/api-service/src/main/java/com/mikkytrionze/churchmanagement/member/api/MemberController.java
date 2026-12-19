package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import com.mikkytrionze.churchmanagement.shared.util.Constants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @GetMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'READ')")
    public ResponseEntity<MemberResponse> getMember(@PathVariable("id") Long id) {
        log.info("Getting member by id: {}", id);

        MemberResponse memberResponse = memberService.getById(id);

        return ResponseEntity.ok(memberResponse);
    }

    /** Read-only directory projection: requires VIEW, never READ, and mounts no mutation. */
    @GetMapping("/{id}/directory")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")
    public ResponseEntity<com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse> getMemberDirectory(
            @PathVariable("id") Long id) {
        return ResponseEntity.ok(memberService.getDirectory(id));
    }

    /** Read-only directory projection for an administrator account with no member row. */
    @GetMapping("/directory/by-user/{userId}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")
    public ResponseEntity<com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse> getAccountDirectory(
            @PathVariable("userId") Long userId) {
        return ResponseEntity.ok(memberService.getDirectoryByUser(userId));
    }

    @GetMapping
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")
    public ResponseEntity<Page<MemberResponse>> getMembers(
            @RequestParam(value = "baptised", required = false) Boolean baptised,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        log.info("Getting all the members by page: {}, baptised: {}", pageable, baptised);

        Page<MemberResponse> page = memberService.getAllMembers(pageable, baptised);

        return ResponseEntity.ok(page);
    }

    @GetMapping("/church-members/{churchId}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")
    public ResponseEntity<Page<MemberResponse>> getChurchMembers(
            @PathVariable("churchId") Long churchId,
            @RequestParam(value = "baptised", required = false) Boolean baptised,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        log.info("Getting all the members of a church: {}, baptised: {}", churchId, baptised);

        Page<MemberResponse> page = memberService.getAllChurchMembers(churchId, pageable, baptised);

        return ResponseEntity.ok(page);
    }

    @Deprecated(forRemoval = false)
    @GetMapping("/church-members/{churchId}/{memberId}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'READ')")
    public ResponseEntity<MemberResponse> getChurchMember(@PathVariable("churchId") Long churchId, @PathVariable("memberId") Long memberId) {
        log.info("Getting church member: {} from church: {} (deprecated in favour of /members/{id})", memberId, churchId);

        MemberResponse member = memberService.getChurchMember(churchId, memberId);

        return ResponseEntity.ok(member);
    }

    @PostMapping
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'CREATE')")
    public ResponseEntity<MemberCreateResponse> createMember(@Valid @RequestBody MemberRequest request) {
        log.info("Creating member in church scope: {}", request.getChurchId());
        Map<String, String> contactErrors =
                MemberContactValidator.validateForCreate(request.getTel(), request.getEmailAddress());
        if (!contactErrors.isEmpty()) {
            throw new MemberContactValidator.ValidationException(contactErrors);
        }
        request.setEmailAddress(MemberContactValidator.normalizeEmailToNull(request.getEmailAddress()));
        MemberCreateResponse response = memberService.saveMember(request);
        log.info("Created member with id: {}", response.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Phone-first contact failure: 422 with field errors. Zero side effects. */
    @ExceptionHandler(MemberContactValidator.ValidationException.class)
    public ResponseEntity<ErrorResponse> handleContactValidation(
            MemberContactValidator.ValidationException ex, HttpServletRequest servletRequest) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", ex.getFieldErrors().entrySet().stream()
                .map(error -> Map.of("field", error.getKey(), "message", String.valueOf(error.getValue())))
                .collect(Collectors.toList()));
        String correlationId = UUID.randomUUID().toString();
        ErrorResponse body = ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.UNPROCESSABLE_ENTITY.value())
                .error(HttpStatus.UNPROCESSABLE_ENTITY.getReasonPhrase())
                .code("VALIDATION_ERROR")
                .message("Request validation failed")
                .path(servletRequest.getRequestURI())
                .correlationId(correlationId)
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    @PostMapping("/guests")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<MemberCreateResponse> createGuest(
            @Valid @RequestBody com.mikkytrionze.churchmanagement.member.api.request.GuestCreateRequest request) {
        log.info("Creating guest in church scope: {}", request.getChurchId());
        MemberCreateResponse response = memberService.createGuest(
                request.getChurchId(), request.getTel(), request.getFirstName(), request.getLastName());
        log.info("Created guest with id: {}", response.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{id}/credentials/retry")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'CREATE')")
    public ResponseEntity<CredentialStatusResponse> retryCredential(@PathVariable("id") Long id) {
        return ResponseEntity.ok(memberService.retryCredential(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'UPDATE')")
    public ResponseEntity<MemberResponse> updateMember(@PathVariable("id") Long id, @Valid @RequestBody UpdateMemberRequest request) {
        log.info("Updating member with id: {}", id);
        MemberResponse response = memberService.updateMember(id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'DELETE')")
    public ResponseEntity<Void> deleteMember(@PathVariable("id") Long id) {
        log.info("Deleting member with id: {}", id);
        memberService.deleteMember(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/search")
    @PreAuthorize("@perm.has(authentication, 'MEMBERS', 'VIEW')")
    public ResponseEntity<Page<MemberResponse>> search(
            @RequestParam(value = "query") String query,
            @RequestParam(value = "baptised", required = false) Boolean baptised,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {

        log.info("Searching for members with query length: {} code points, baptised: {}",
                query == null ? 0 : query.codePointCount(0, query.length()), baptised);

        Page<MemberResponse> results = memberService.searchMembers(query, pageable, baptised);

        log.info("Member search completed with {} matching members (Total elements: {})",
                results.getNumberOfElements(), results.getTotalElements());
        return ResponseEntity.ok(results);
    }
}
