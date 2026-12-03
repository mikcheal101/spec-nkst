package com.mikkytrionze.churchmanagement.church.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** T029 - service-level rules for the church-list search term. */
@ExtendWith(MockitoExtension.class)
class ChurchServiceImplSearchTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchCreateAuditService churchCreateAuditService;
    @Mock private ChurchResponseCache churchResponseCache;

    @InjectMocks private ChurchServiceImpl churchService;

    private Church church() {
        return Church.builder().name("GRACE").address("1 Grace Way").status("ACTIVE").churchType("PARENT").build();
    }

    private Page<Church> page(Pageable pageable) {
        return new PageImpl<>(List.of(church()), pageable, 1);
    }

    @Test
    void trimsTheSearchTermAndAppliesDefaultSortForSuperAdmin() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.searchAll(eq("grace"), any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(1)));

        churchService.getChurches(PageRequest.of(0, 10), "  grace  ");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(churchRepository).searchAll(eq("grace"), captor.capture());
        Sort sort = captor.getValue().getSort();
        assertThat(sort.getOrderFor("name")).isNotNull();
        assertThat(sort.getOrderFor("name").isAscending()).isTrue();
        assertThat(sort.getOrderFor("id")).isNotNull();
        assertThat(sort.getOrderFor("id").isAscending()).isTrue();
    }

    @Test
    void blankSearchBehavesAsAbsent() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findAll(any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(0)));

        churchService.getChurches(PageRequest.of(0, 10), "   ");

        verify(churchRepository).findAll(any(Pageable.class));
        verify(churchRepository, never()).searchAll(any(), any());
    }

    @Test
    void scopedSearchUsesTheScopedIdQuery() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L, 2L));
        when(churchRepository.searchByIdIn(eq(Set.of(1L, 2L)), eq("grace"), any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(2)));

        churchService.getChurches(PageRequest.of(0, 10), "grace");

        verify(churchRepository).searchByIdIn(eq(Set.of(1L, 2L)), eq("grace"), any(Pageable.class));
        verify(churchRepository, never()).searchAll(any(), any());
    }

    @Test
    void emptyScopeReturnsAnEmptyPageWithoutQuerying() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        Page<?> result = churchService.getChurches(PageRequest.of(0, 10), "grace");

        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getContent()).isEmpty();
        verify(churchRepository, never()).searchByIdIn(any(), any(), any());
    }

    @Test
    void explicitSortIsNotOverridden() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        Pageable explicit = PageRequest.of(0, 10, Sort.by("address").descending());
        when(churchRepository.searchAll(eq("grace"), any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(1)));

        churchService.getChurches(explicit, "grace");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(churchRepository).searchAll(eq("grace"), captor.capture());
        assertThat(captor.getValue().getSort().getOrderFor("address")).isNotNull();
        assertThat(captor.getValue().getSort().getOrderFor("name")).isNull();
    }

    @Test
    void oneHundredCodePointsAreAccepted() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.searchAll(any(), any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(1)));

        String term = "a".repeat(100);
        churchService.getChurches(PageRequest.of(0, 10), term);

        verify(churchRepository).searchAll(eq(term), any(Pageable.class));
    }

    @Test
    void unicodeCodePointBoundaryIsCountedPerCodePoint() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.searchAll(any(), any(Pageable.class)))
                .thenAnswer(invocation -> page(invocation.getArgument(1)));

        String accepted = "😀".repeat(100);
        churchService.getChurches(PageRequest.of(0, 10), accepted);
        verify(churchRepository).searchAll(eq(accepted), any(Pageable.class));

        String rejected = "😀".repeat(101);
        assertThatThrownBy(() -> churchService.getChurches(PageRequest.of(0, 10), rejected))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("100 characters or fewer");
    }

    @Test
    void oneHundredAndOneCodePointsAreRejected() {
        String term = "a".repeat(101);

        assertThatThrownBy(() -> churchService.getChurches(PageRequest.of(0, 10), term))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("100 characters or fewer");
        verify(churchRepository, never()).searchAll(any(), any());
    }
}
