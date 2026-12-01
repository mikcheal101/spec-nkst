package com.mikkytrionze.churchmanagement.search.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailabilityStatus;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardProviderProperties;
import com.mikkytrionze.churchmanagement.search.api.request.SearchReindexRequest;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxLease;
import com.mikkytrionze.churchmanagement.search.application.service.SearchServiceResult;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** T001/T019/T021 - value-object invariants used by the search and dashboard flows. */
class SearchDomainModelTest {

    @Test
    void entityTypeAliasesAndIndexNamesFollowTheConfiguredPrefix() {
        assertThat(SearchEntityType.CHURCH.readAlias("nkst")).isEqualTo("nkst-churches-search");
        assertThat(SearchEntityType.CHURCH.writeAlias("nkst")).isEqualTo("nkst-churches-write");
        assertThat(SearchEntityType.MEMBER.readAlias("nkst")).isEqualTo("nkst-members-search");
        assertThat(SearchEntityType.MEMBER.writeAlias("nkst")).isEqualTo("nkst-members-write");
        assertThat(SearchEntityType.CHURCH.physicalIndex("nkst", 2)).isEqualTo("nkst-churches-v2");
        assertThat(SearchEntityType.MEMBER.physicalIndex("nkst", 1)).isEqualTo("nkst-members-v1");
        assertThat(SearchEntityType.CHURCH.requiredPermission()).isEqualTo("CHURCH:VIEW");
        assertThat(SearchEntityType.MEMBER.labelKey()).isEqualTo("search.groups.people");
        assertThat(SearchEntityType.MEMBER.hydratorBeanName()).isEqualTo("memberSearchDocumentHydrator");
    }

    @Test
    void searchQueryNormalizesNullsAndValidatesBounds() {
        SearchQuery query = new SearchQuery(null, null, null, null, 5, 0, false);
        assertThat(query.trimmedQuery()).isEmpty();
        assertThat(query.originalQuery()).isEmpty();
        assertThat(query.normalizedQuery()).isEmpty();
        assertThat(query.types()).isEmpty();

        assertThatThrownBy(() -> new SearchQuery("a", "a", "a", Set.of(), 0, 0, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchQuery("a", "a", "a", Set.of(), 51, 0, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SearchQuery("a", "a", "a", Set.of(), 5, -1, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void searchDocumentRejectsMissingTypeAndDefaultsFields() {
        assertThatThrownBy(() -> new SearchDocument(null, 1L, Map.of(), 1L))
                .isInstanceOf(IllegalArgumentException.class);

        SearchDocument document = new SearchDocument(SearchEntityType.CHURCH, 1L, null, 1L);
        assertThat(document.fields()).isEmpty();
    }

    @Test
    void groupAndResultDefaultCollections() {
        assertThat(new SearchGroup(SearchEntityType.CHURCH, "Churches", 0, false, null).results()).isEmpty();
        assertThat(new SearchResult(SearchEntityType.MEMBER, 1L, "Ada", null, null, "/members/1", null).facets())
                .isEmpty();
    }

    @Test
    void serviceResultDefaultsGroupsAndBecomesImmutable() {
        assertThat(new SearchServiceResult(null, "ELASTICSEARCH", false, 1, null).groups()).isEmpty();
        assertThatThrownBy(() -> new SearchServiceResult(null, "ELASTICSEARCH", false, 1, List.of())
                .groups().add(new SearchGroup(SearchEntityType.CHURCH, "C", 0, false, List.of())))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void reindexRequestAndLeaseExposeTheirValues() {
        SearchReindexRequest request = new SearchReindexRequest(List.of("CHURCH"), true);
        assertThat(request.types()).containsExactly("CHURCH");
        assertThat(request.dryRun()).isTrue();

        SearchOutboxLease lease = new SearchOutboxLease();
        assertThat(lease.workerId()).isNotBlank();
    }

    @Test
    void counterAvailabilityFactories() {
        assertThat(CounterAvailability.available(0).isAvailable()).isTrue();
        assertThat(CounterAvailability.available(3).value()).isEqualTo(3L);
        assertThat(CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT).status())
                .isEqualTo(CounterAvailabilityStatus.UNAVAILABLE);
        assertThat(CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR).status())
                .isEqualTo(CounterAvailabilityStatus.ERROR);
        assertThat(CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR).isAvailable()).isFalse();
    }

    @Test
    void providerPropertiesResolveContributionsAndProjects() {
        DashboardProviderProperties properties = new DashboardProviderProperties();
        properties.getContributions().setEnabled(true);
        properties.getProjects().setUrl("http://projects.test");

        assertThat(properties.provider("contributions").isEnabled()).isTrue();
        assertThat(properties.provider("PROJECTS").getUrl()).isEqualTo("http://projects.test");
        assertThat(properties.provider("anything-else")).isSameAs(properties.getProjects());
    }
}
