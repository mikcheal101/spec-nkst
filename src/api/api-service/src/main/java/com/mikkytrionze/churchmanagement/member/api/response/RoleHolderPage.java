package com.mikkytrionze.churchmanagement.member.api.response;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;

/**
 * Page of management role-holder rows that also carries the local {@code roleAuditProvenance}
 * marker. Extends {@link PageImpl} so the existing paging JSON shape (content, totalElements,
 * totalPages, number, size) is preserved for consumers.
 */
public class RoleHolderPage extends PageImpl<RoleHolderResponse> {

    public RoleHolderPage(List<RoleHolderResponse> content, Pageable pageable, long total) {
        super(content, pageable, total);
    }
}
