package com.mikkytrionze.churchmanagement.member.api;

import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toChurchId;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toQueueBound;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toQueuePage;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toQueueSize;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toQueueState;
import static com.mikkytrionze.churchmanagement.member.api.MemberVerificationRequestCoercion.toSubmissionId;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Church-scoped verification review reads.
 *
 * <p>Scope comes from the server-side principal only: the path
 * {@code churchId} must sit inside the caller subtree or the read fails
 * closed with no data.
 */
@RestController
@RequiredArgsConstructor
public class MemberVerificationReviewController {

    private final MemberVerificationStatusRepository verificationStatusRepository;
    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final MemberVerificationQueueAuditSupport auditSupport;

    @GetMapping("/api/v1/churches/{churchId}/verifications")
    public ResponseEntity<Map<String, Object>> listVerifications(
            @PathVariable("churchId") String churchIdRaw,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "page", required = false, defaultValue = "1") String pageRaw,
            @RequestParam(value = "size", required = false, defaultValue = "20") String sizeRaw,
            HttpServletRequest request) {
        Long churchId = toChurchId(churchIdRaw);
        if (!securityUtils.hasChurchScope(churchId, true)) {
            throw new AccessDeniedException("Church scope denied");
        }
        String normState = toQueueState(state);
        LocalDateTime fromAt = toQueueBound(from, "from");
        LocalDateTime toAt = toQueueBound(to, "to");
        int page = toQueuePage(pageRaw);
        int size = toQueueSize(sizeRaw);
        Pageable pageable = PageRequest.of(page - 1, size, Sort.by("memberId").ascending());
        Page<MemberVerificationStatus> found = verificationStatusRepository
                .findQueueByChurchIdAndFilters(churchId, normState, fromAt, toAt, pageable);
        auditSupport.emitQueueAudit(churchId, normState, from, to, page, size,
                found.getTotalElements(), request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", toQueueItems(found.getContent(), String.valueOf(churchId)));
        body.put("page", page);
        body.put("size", size);
        body.put("total", found.getTotalElements());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/api/v1/churches/{churchId}/verifications/{submissionId}")
    public ResponseEntity<Map<String, Object>> getVerification(
            @PathVariable("churchId") String churchIdRaw,
            @PathVariable("submissionId") String submissionIdRaw,
            HttpServletRequest request) {
        Long churchId = toChurchId(churchIdRaw);
        if (!securityUtils.hasChurchScope(churchId, true)) {
            throw new AccessDeniedException("Church scope denied");
        }
        Long memberId = toSubmissionId(submissionIdRaw);
        MemberVerificationStatus row = verificationStatusRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Submission not found"));
        Member member = memberRepository.findById(memberId).orElse(null);
        if (member == null || member.getChurch() == null
                || !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Submission not found");
        }
        auditSupport.emitSingleAudit(churchId, memberId, request);
        return ResponseEntity.ok(toQueueItem(row, String.valueOf(churchId), member));
    }

    private List<Map<String, Object>> toQueueItems(
            List<MemberVerificationStatus> rows, String churchId) {
        List<Long> ids = new ArrayList<>();
        for (MemberVerificationStatus row : rows) {
            ids.add(row.getMemberId());
        }
        Map<Long, Member> members = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            memberRepository.findAllById(ids).forEach(m -> members.put(m.getId(), m));
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (MemberVerificationStatus row : rows) {
            items.add(toQueueItem(row, churchId, members.get(row.getMemberId())));
        }
        return items;
    }

    private Map<String, Object> toQueueItem(
            MemberVerificationStatus row, String churchId, Member member) {
        String type = "baptism";
        if (member != null && !member.isBaptised()) {
            type = "communicant";
        }
        LocalDateTime at = row.getEffectiveAt() != null ? row.getEffectiveAt()
                : LocalDateTime.now(ZoneOffset.UTC);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", String.valueOf(row.getMemberId()));
        item.put("memberId", String.valueOf(row.getMemberId()));
        item.put("churchId", churchId);
        item.put("type", type);
        item.put("state", row.getStatus());
        item.put("version", row.getVersion() == null ? 1 : row.getVersion());
        item.put("submittedAt", at.atOffset(ZoneOffset.UTC).toString());
        return item;
    }
}
