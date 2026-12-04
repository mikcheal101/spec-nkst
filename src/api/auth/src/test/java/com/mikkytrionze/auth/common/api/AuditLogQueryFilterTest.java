package com.mikkytrionze.auth.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpServletRequest;

@ExtendWith(MockitoExtension.class)
class AuditLogQueryFilterTest {

    @Mock
    private AuditLogRepository repository;
    @Mock
    private com.mikkytrionze.auth.common.application.service.RateLimitService rateLimitService;
    @InjectMocks
    private AuditLogController controller;

    private final Pageable pageable = PageRequest.of(0, 20);

    @Test
    void everyFilterIsForwardedToTheQueryBeforePagination() {
        Page<AuditLog> page = new PageImpl<>(List.of(AuditLog.builder().id("1").build()), pageable, 1);
        when(repository.search(eq("USER_ROLE_ASSIGNED"), eq("admin-a"), eq(100L), eq("7"),
                eq("USER"), eq("corr-1"), eq(pageable))).thenReturn(page);

        Page<AuditLog> result = controller.list(" USER_ROLE_ASSIGNED ", " admin-a ", 100L, 7L,
                " corr-1 ", pageable, new MockHttpServletRequest());

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(repository).search("USER_ROLE_ASSIGNED", "admin-a", 100L, "7", "USER", "corr-1", pageable);
    }

    @Test
    void blankFiltersBecomeNullInsteadOfEmptyStrings() {
        when(repository.search(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        controller.list("  ", "", null, null, "  ", pageable, new MockHttpServletRequest());

        verify(repository).search(null, null, null, null, null, null, pageable);
    }

    @Test
    void actorUserIdIsForwardedAsAQueryLevelFilter() {
        Page<AuditLog> page = new PageImpl<>(List.of(AuditLog.builder().id("1").build()), pageable, 1);
        when(repository.search(isNull(), isNull(), eq(100L), isNull(), isNull(), isNull(), eq(pageable)))
                .thenReturn(page);

        Page<AuditLog> result = controller.list(null, null, 100L, null, null, pageable,
                new MockHttpServletRequest());

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(repository).search(null, null, 100L, null, null, null, pageable);
    }
}
