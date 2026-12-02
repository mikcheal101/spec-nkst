package com.mikkytrionze.churchmanagement.search.api;

import com.mikkytrionze.churchmanagement.search.api.request.SearchReindexRequest;
import com.mikkytrionze.churchmanagement.search.api.response.SearchReindexResponse;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.application.service.SearchReindexService;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** T067 - super-admin-only administrative reindex and outbox recovery commands. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/search")
public class AdminSearchReindexController {

    private final SearchReindexService reindexService;
    private final SearchOutboxService outboxService;

    @PostMapping("/reindex")
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','SUPER_ADMIN')")
    public ResponseEntity<SearchReindexResponse> reindex(
            @RequestBody(required = false) SearchReindexRequest request) {
        if (reindexService.isRunning()) {
            throw new SearchException(SearchErrorCode.REINDEX_IN_PROGRESS);
        }
        List<SearchEntityType> types = null;
        if (request != null && request.types() != null && !request.types().isEmpty()) {
            types = request.types().stream().map(value -> {
                try {
                    return SearchEntityType.valueOf(value.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException exception) {
                    throw new SearchException(SearchErrorCode.INVALID_RESULT_TYPE, "Unknown reindex type: " + value);
                }
            }).toList();
        }
        boolean dryRun = request != null && Boolean.TRUE.equals(request.dryRun());
        SearchReindexResponse response = reindexService.reindex(types, dryRun);
        return ResponseEntity.ok(response);
    }

    /** Re-queues terminal outbox failures after an operator fixes the underlying cause. */
    @PostMapping("/outbox/requeue")
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','SUPER_ADMIN')")
    public ResponseEntity<Map<String, Integer>> requeueFailedOutboxRows() {
        return ResponseEntity.ok(Map.of("requeued", outboxService.requeueFailed()));
    }
}
