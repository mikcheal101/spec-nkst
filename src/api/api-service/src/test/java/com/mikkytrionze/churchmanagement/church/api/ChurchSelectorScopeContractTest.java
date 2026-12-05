package com.mikkytrionze.churchmanagement.church.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.application.service.ChurchCreateAuditService;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchResponseCache;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchServiceImpl;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * T026 - the selector's source endpoint is scoped server-side. No client-supplied scope
 * parameter exists; the only inputs are search/page/sort, and the resolved scope comes from
 * the authenticated principal.
 */
@ExtendWith(MockitoExtension.class)
class ChurchSelectorScopeContractTest {

    @Mock
    private ChurchRepository churchRepository;
    @Mock
    private SecurityUtils securityUtils;
    @Mock
    private ChurchCreateAuditService churchCreateAuditService;
    @Mock
    private ChurchResponseCache churchResponseCache;

    @InjectMocks
    private ChurchServiceImpl service;

    private final Pageable pageable = PageRequest.of(0, 2);
    private final Set<Long> scope = Set.of(1L, 2L, 3L);

    private Church church(long id, String name) {
        return Church.builder().id(id).name(name).address(name + " address").build();
    }

    @Test
    void listUsesOnlyTheResolvedScopeAcrossPages() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(churchRepository.findByIdIn(eq(scope), any(Pageable.class))).thenReturn(
                new PageImpl<>(List.of(church(1L, "A"), church(2L, "A1")), pageable, 3));

        var page = service.getChurches(pageable);

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(c -> c.getName()).containsExactly("A", "A1");
        verify(churchRepository).findByIdIn(eq(scope), any(Pageable.class));
        verify(churchRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void searchUsesTheResolvedScopeAndNeverTheGlobalSearch() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(churchRepository.searchByIdIn(eq(scope), eq("B"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        var page = service.getChurches(pageable, "B");

        assertThat(page.getTotalElements()).isZero();
        verify(churchRepository).searchByIdIn(eq(scope), eq("B"), any(Pageable.class));
        verify(churchRepository, never()).searchAll(any(), any());
    }

    @Test
    void emptyScopeReturnsAnEmptyPageWithoutQueryingForRows() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        assertThat(service.getChurches(pageable).getTotalElements()).isZero();
        assertThat(service.getChurches(pageable, "B").getTotalElements()).isZero();
        verify(churchRepository, never()).findByIdIn(any(), any());
        verify(churchRepository, never()).searchByIdIn(any(), any(), any());
    }
}
