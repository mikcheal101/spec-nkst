package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Resolves ancestor chains without touching lazy JPA proxies. */
class ChurchAncestryResolverTest {

    @Test
    void resolvesTheFullPathNearestFirst() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findParentIdById(10L)).thenReturn(Optional.of(2L));
        when(repository.findNameById(2L)).thenReturn(Optional.of("ROOT"));
        when(repository.findParentIdById(2L)).thenReturn(Optional.of(1L));
        when(repository.findNameById(1L)).thenReturn(Optional.of("CENTRAL"));
        when(repository.findParentIdById(1L)).thenReturn(Optional.empty());

        ChurchAncestry ancestry = new ChurchAncestryResolver(repository).resolve(10L);

        assertThat(ancestry.parentId()).isEqualTo(2L);
        assertThat(ancestry.parentName()).isEqualTo("ROOT");
        assertThat(ancestry.pathIds()).containsExactly(2L, 1L);
    }

    @Test
    void rootChurchHasAnEmptyAncestry() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findParentIdById(10L)).thenReturn(Optional.empty());

        assertThat(new ChurchAncestryResolver(repository).resolve(10L)).isEqualTo(ChurchAncestry.empty());
        assertThat(new ChurchAncestryResolver(repository).resolve(null)).isEqualTo(ChurchAncestry.empty());
    }

    @Test
    void missingParentNameIsTolerated() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findParentIdById(10L)).thenReturn(Optional.of(2L));
        when(repository.findNameById(2L)).thenReturn(Optional.empty());
        when(repository.findParentIdById(2L)).thenReturn(Optional.empty());

        ChurchAncestry ancestry = new ChurchAncestryResolver(repository).resolve(10L);

        assertThat(ancestry.parentId()).isEqualTo(2L);
        assertThat(ancestry.parentName()).isNull();
        assertThat(ancestry.pathIds()).containsExactly(2L);
    }

    @Test
    void depthGuardStopsRunawayAncestorChains() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findNameById(1L)).thenReturn(Optional.of("N1"));
        org.mockito.Mockito.when(repository.findParentIdById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> Optional.of(invocation.getArgument(0, Long.class) + 1L));

        ChurchAncestry ancestry = new ChurchAncestryResolver(repository).resolve(0L);

        assertThat(ancestry.pathIds()).hasSize(64);
        assertThat(ancestry.pathIds().getFirst()).isEqualTo(1L);
    }

    @Test
    void cyclesAreBrokenAtTheDepthGuard() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findParentIdById(1L)).thenReturn(Optional.of(2L));
        when(repository.findParentIdById(2L)).thenReturn(Optional.of(1L));
        when(repository.findNameById(2L)).thenReturn(Optional.of("B"));

        ChurchAncestry ancestry = new ChurchAncestryResolver(repository).resolve(1L);

        assertThat(ancestry.pathIds()).containsExactly(2L, 1L);
    }
}
