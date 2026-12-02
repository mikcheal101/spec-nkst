package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** T049 - projection of authoritative rows into derived index documents. */
class SearchDocumentFactoryTest {

    private final SearchDocumentFactory factory = new SearchDocumentFactory();

    @Test
    void churchDocumentIncludesHierarchyAndVersion() {
        Church parent = Church.builder().id(1L).name("CENTRAL").build();
        Church grandParent = Church.builder().id(2L).name("ROOT").parentChurch(parent).build();
        Church church = Church.builder()
                .id(10L)
                .name("GRACE")
                .address("1 Grace Way")
                .status("ACTIVE")
                .churchType("SUB_CHURCH")
                .parentChurch(grandParent)
                .createdAt(LocalDateTime.of(2026, 1, 1, 0, 0))
                .build();

        SearchDocument document = factory.church(church, 99L);

        assertThat(document.type()).isEqualTo(SearchEntityType.CHURCH);
        assertThat(document.id()).isEqualTo(10L);
        assertThat(document.documentVersion()).isEqualTo(99L);
        assertThat(document.fields())
                .containsEntry("id", 10L)
                .containsEntry("name", "GRACE")
                .containsEntry("address", "1 Grace Way")
                .containsEntry("parentChurchId", 2L)
                .containsEntry("parentChurchName", "ROOT")
                .containsEntry("documentVersion", 99L);
        assertThat(document.fields().get("pathIds")).isEqualTo(java.util.List.of(2L, 1L));
        assertThat(document.fields().get("updatedAt")).isEqualTo(
                LocalDateTime.of(2026, 1, 1, 0, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli());
    }

    @Test
    void churchDocumentUsesTheRepositoryResolverWhenAvailable() {
        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.findParentIdById(10L)).thenReturn(Optional.of(2L));
        when(repository.findNameById(2L)).thenReturn(Optional.of("ROOT"));
        when(repository.findParentIdById(2L)).thenReturn(Optional.empty());
        SearchDocumentFactory resolved = new SearchDocumentFactory(null,
                new ChurchAncestryResolver(repository));
        Church church = Church.builder().id(10L).name("GRACE").build();

        SearchDocument document = resolved.church(church, 3L);

        assertThat(document.fields())
                .containsEntry("parentChurchId", 2L)
                .containsEntry("parentChurchName", "ROOT");
        assertThat(document.fields().get("pathIds")).isEqualTo(java.util.List.of(2L));
    }

    @Test
    void churchDocumentToleratesMissingOptionalFieldsAndTimestamps() {
        Church church = Church.builder().id(11L).build();

        SearchDocument document = factory.church(church, 1L);

        assertThat(document.fields()).containsEntry("id", 11L).containsEntry("pathIds", java.util.List.of());
        assertThat(document.fields()).doesNotContainKeys("name", "address", "parentChurchId", "parentChurchName");
        assertThat(document.fields().get("updatedAt")).isInstanceOf(Long.class);
    }

    @Test
    void updatedAtTakesPrecedenceOverCreatedAt() {
        LocalDateTime created = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime updated = LocalDateTime.of(2026, 3, 1, 0, 0);
        Church church = Church.builder().id(12L).createdAt(created).updatedAt(updated).build();

        SearchDocument document = factory.church(church, 1L);

        assertThat(document.fields().get("updatedAt")).isEqualTo(
                updated.toInstant(java.time.ZoneOffset.UTC).toEpochMilli());
    }

    @Test
    void memberDocumentBuildsFullNameRolesAndChurchContext() {
        Church church = Church.builder().id(5L).name("CENTRAL").build();
        Member member = Member.builder()
                .id(20L)
                .firstName("Ada")
                .middleName("N")
                .lastName("Okafor")
                .tel("0800")
                .emailAddress("ada@example.test")
                .isAdmin(true)
                .userType("elder")
                .isBaptised(true)
                .church(church)
                .createdAt(LocalDateTime.of(2026, 2, 1, 12, 0))
                .build();

        SearchDocument document = factory.member(member, 7L);

        assertThat(document.type()).isEqualTo(SearchEntityType.MEMBER);
        assertThat(document.fields())
                .containsEntry("fullName", "Ada N Okafor")
                .containsEntry("firstName", "Ada")
                .containsEntry("middleName", "N")
                .containsEntry("lastName", "Okafor")
                .containsEntry("tel", "0800")
                .containsEntry("emailAddress", "ada@example.test")
                .containsEntry("churchId", 5L)
                .containsEntry("churchName", "CENTRAL")
                .containsEntry("isBaptised", true)
                .containsEntry("documentVersion", 7L);
        assertThat(document.fields().get("roles")).isEqualTo(java.util.List.of("ADMIN", "ELDER"));
    }

    @Test
    void memberDocumentIncludesLeadershipFacetsFromAuthoritativeAssociations() {
        PastorRepository pastors = mock(PastorRepository.class);
        ElderRepository elders = mock(ElderRepository.class);
        DeaconRepository deacons = mock(DeaconRepository.class);
        when(pastors.findMemberIdsByMemberIdIn(org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(List.of(30L));
        when(elders.findMemberIdsByMemberIdIn(org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(List.of(30L));
        when(deacons.findMemberIdsByMemberIdIn(org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(List.of(30L));
        SearchDocumentFactory factory = new SearchDocumentFactory(
                new SearchRoleFacetResolver(pastors, elders, deacons));
        Member member = Member.builder().id(30L).firstName("Ada").lastName("Okafor").build();

        SearchDocument document = factory.member(member, 8L);

        assertThat(document.fields().get("roles")).isEqualTo(List.of("PASTOR", "ELDER", "DEACON"));
    }

    @Test
    void legacyRoleFallbackIgnoresBlankUserType() {
        Member member = Member.builder().id(22L).isAdmin(true).userType("  ").build();

        SearchDocument document = factory.member(member, 2L);

        assertThat(document.fields().get("roles")).isEqualTo(List.of("ADMIN"));
    }

    @Test
    void nullRolesAreNormalizedToAnEmptyList() {
        Member member = Member.builder().id(23L).firstName("Ada").build();

        SearchDocument document = factory.member(member, 1L, null);

        assertThat(document.fields().get("roles")).isEqualTo(List.of());
    }

    @Test
    void memberDocumentToleratesMissingNamesAndChurch() {
        Member member = Member.builder().id(21L).build();

        SearchDocument document = factory.member(member, 1L);

        assertThat(document.fields()).containsEntry("fullName", "");
        assertThat(document.fields().get("roles")).isEqualTo(java.util.List.of());
        assertThat(document.fields()).doesNotContainKeys("firstName", "lastName", "middleName", "tel",
                "emailAddress", "churchId", "churchName");
    }
}
