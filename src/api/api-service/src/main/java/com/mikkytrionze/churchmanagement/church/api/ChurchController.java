package com.mikkytrionze.churchmanagement.church.api;

import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.Constants;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/churches")
public class ChurchController {

    private final ChurchService churchService;
    private final MemberService memberService;
    private final SubChurchAdminAssignmentService subChurchAdminAssignmentService;
    private final SecurityUtils securityUtils;

    /**
     * Maximum accepted church search-term length after trimming, matching the selector
     * contract. Intentionally smaller than the global {@code SearchQueryNormalizer}
     * bound (HYG-US3-MAG-004): the church path is a scoped prefix lookup with its own
     * rejection message, so the two caps are not unified. Either bound rejects with the
     * same observable 400 shape documented for its own endpoint.
     */
    private static final int MAX_SEARCH_CODE_POINTS = 100;

    @GetMapping
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")
    public ResponseEntity<Page<ChurchResponse>> getChurches(
            @RequestParam(value = "search", required = false) String search,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        String effectiveSearch = search == null ? null : search.trim();
        if (effectiveSearch != null && !effectiveSearch.isEmpty()
                && effectiveSearch.codePointCount(0, effectiveSearch.length()) > MAX_SEARCH_CODE_POINTS) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "Search term must be 100 characters or fewer");
        }
        Page<ChurchResponse> churches = this.churchService.getChurches(pageable, effectiveSearch);
        return ResponseEntity.ok().body(churches);
    }

    @PostMapping
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'CREATE')")
    public ResponseEntity<ChurchResponse> createChurch(@RequestBody @Valid ChurchRequest churchRequest) {
        ChurchResponse churchResponse = this.churchService.createChurch(churchRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(churchResponse);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")
    public ResponseEntity<ChurchResponse> updateChurch(
            @PathVariable("id") Long id,
            @RequestBody @Valid ChurchRequest churchRequest) {
        ChurchResponse churchResponse = this.churchService.updateChurch(id, churchRequest);
        return ResponseEntity.ok().body(churchResponse);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'READ')")
    public ResponseEntity<ChurchResponse> getChurch(@PathVariable("id") Long id) {
        ChurchResponse churchResponse = this.churchService.getChurch(id);
        return ResponseEntity.ok().body(churchResponse);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'DELETE')")
    public ResponseEntity<Void> deleteChurch(@PathVariable("id") Long id) {
        this.churchService.deleteChurch(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/sub-churches/{id}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")
    public ResponseEntity<Page<ChurchResponse>> getSubChurches(
            @PathVariable("id") Long id,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        Page<ChurchResponse> subChurches = this.churchService.getSubChurches(id, pageable);
        return ResponseEntity.ok(subChurches);
    }

    @GetMapping("/{parentChurchId}/sub-churches")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'VIEW')")
    public ResponseEntity<Page<ChurchResponse>> getSubChurchesByParent(
            @PathVariable("parentChurchId") Long parentChurchId,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        Page<ChurchResponse> subChurches = this.churchService.getSubChurches(parentChurchId, pageable);
        return ResponseEntity.ok(subChurches);
    }

    @GetMapping("/church-admins/{churchId}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")
    public ResponseEntity<Page<MemberResponse>> fetchChurchAdmins(
            @PathVariable("churchId") Long churchId,
            @PageableDefault(size = Constants.PAGE_SIZE) Pageable pageable) {
        securityUtils.assertChurchScope(churchId);
        Page<MemberResponse> admins = this.memberService.fetchProspectiveAdmins(churchId, pageable);
        return ResponseEntity.ok().body(admins);
    }

    @GetMapping("/{churchId}/admin-assignments")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'READ')")
    public ResponseEntity<java.util.List<SubChurchAdminAssignmentResponse>> listSubChurchAdminAssignments(@PathVariable Long churchId) {
        return ResponseEntity.ok(subChurchAdminAssignmentService.list(churchId));
    }

    @PostMapping("/{churchId}/admin-assignments")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")
    public ResponseEntity<SubChurchAdminAssignmentResponse> assignSubChurchAdministrator(
            @PathVariable Long churchId,
            @RequestBody @Valid SubChurchAdminAssignmentRequest request) {
        SubChurchAdminAssignmentResponse response = subChurchAdminAssignmentService.assign(churchId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{churchId}/admin-assignments/{assignmentId}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")
    public ResponseEntity<SubChurchAdminAssignmentResponse> changeSubChurchAdministratorAssignment(
            @PathVariable Long churchId,
            @PathVariable Long assignmentId,
            @RequestBody @Valid SubChurchAdminAssignmentRequest request) {
        return ResponseEntity.ok(subChurchAdminAssignmentService.change(churchId, assignmentId, request));
    }

    @DeleteMapping("/{churchId}/admin-assignments/{assignmentId}")
    @PreAuthorize("@perm.has(authentication, 'CHURCH', 'UPDATE')")
    public ResponseEntity<Void> removeSubChurchAdministratorAssignment(
            @PathVariable Long churchId,
            @PathVariable Long assignmentId) {
        subChurchAdminAssignmentService.remove(churchId, assignmentId);
        return ResponseEntity.noContent().build();
    }
}
