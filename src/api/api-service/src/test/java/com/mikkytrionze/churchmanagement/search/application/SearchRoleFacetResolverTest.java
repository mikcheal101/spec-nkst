package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class SearchRoleFacetResolverTest {

    @Test
    void resolvesAllAuthoritativeLeadershipFacets() {
        PastorRepository pastors = mock(PastorRepository.class);
        ElderRepository elders = mock(ElderRepository.class);
        DeaconRepository deacons = mock(DeaconRepository.class);
        when(pastors.findMemberIdsByMemberIdIn(anyCollection())).thenReturn(List.of(1L));
        when(elders.findMemberIdsByMemberIdIn(anyCollection())).thenReturn(List.of(1L));
        when(deacons.findMemberIdsByMemberIdIn(anyCollection())).thenReturn(List.of(1L));
        SearchRoleFacetResolver resolver = new SearchRoleFacetResolver(pastors, elders, deacons);

        Member member = Member.builder().id(1L).isAdmin(true).userType(" elder ").build();

        assertThat(resolver.resolve(member)).containsExactly("ADMIN", "ELDER", "PASTOR", "DEACON");
        assertThat(resolver.resolveAll(List.of(member))).containsEntry(1L,
                List.of("ADMIN", "ELDER", "PASTOR", "DEACON"));
    }

    @Test
    void toleratesNullAndIncompleteMembers() {
        SearchRoleFacetResolver resolver = new SearchRoleFacetResolver(null, null, null);

        assertThat(resolver.resolve(null)).isEmpty();
        assertThat(resolver.resolve(Member.builder().build())).isEmpty();
        assertThat(resolver.resolveAll(null)).isEmpty();
        assertThat(resolver.resolveAll(List.of())).isEmpty();
        assertThat(resolver.resolveAll(java.util.Arrays.asList(
                null, Member.builder().build(), Member.builder().id(2L).build())))
                .containsEntry(2L, List.of());
    }

    @Test
    void allNullOrUnsavedMembersProduceNoFacets() {
        SearchRoleFacetResolver resolver = new SearchRoleFacetResolver(null, null, null);

        assertThat(resolver.resolveAll(java.util.Arrays.asList(null, Member.builder().build()))).isEmpty();
    }

    @Test
    void blankUserTypeDoesNotCreateAnEmptyFacet() {
        SearchRoleFacetResolver resolver = new SearchRoleFacetResolver(null, null, null);
        Member member = Member.builder().id(3L).userType("  ").build();

        assertThat(resolver.resolve(member)).isEmpty();
    }
}
