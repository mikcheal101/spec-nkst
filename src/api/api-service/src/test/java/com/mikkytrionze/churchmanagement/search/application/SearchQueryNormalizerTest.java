package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.util.List;
import org.junit.jupiter.api.Test;

/** T037 - query normalization and validation boundaries. */
class SearchQueryNormalizerTest {

    private final SearchQueryNormalizer normalizer = new SearchQueryNormalizer();

    @Test
    void trimsCollapsesNormalizesAndLowercases() {
        SearchQuery query = normalizer.normalize("  Grace   ＣＨＵＲＣＨ  ", null, 5, 0, false);

        assertThat(query.trimmedQuery()).isEqualTo("Grace   ＣＨＵＲＣＨ");
        assertThat(query.normalizedQuery()).isEqualTo("grace church");
    }

    @Test
    void punctuationAndNonLatinTextPassThrough() {
        assertThat(normalizer.normalize("Café!", null, 5, 0, false).normalizedQuery())
                .isEqualTo("café!");
        assertThat(normalizer.normalize("Привет", null, 5, 0, false).normalizedQuery())
                .isEqualTo("привет");
    }

    @Test
    void acceptsTwoHundredCodePointsAndRejectsTwoHundredAndOne() {
        assertThat(normalizer.normalize("a".repeat(200), null, 5, 0, false).normalizedQuery())
                .hasSize(200);
        assertThatThrownBy(() -> normalizer.normalize("a".repeat(201), null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.QUERY_TOO_LONG);
    }

    @Test
    void countsUnicodeCodePointsRatherThanUtf16Units() {
        String twoHundredEmoji = "😀".repeat(200);
        assertThat(twoHundredEmoji.length()).isEqualTo(400);
        assertThat(normalizer.normalize(twoHundredEmoji, null, 5, 0, false).normalizedQuery())
                .hasSize(400);

        assertThatThrownBy(() -> normalizer.normalize("😀".repeat(201), null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.QUERY_TOO_LONG);
    }

    @Test
    void rejectsOutOfRangeLimitsPageAndUnsupportedTypes() {
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 51, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_LIMIT);
        assertThatThrownBy(() -> normalizer.normalize("grace", List.of("ANNOUNCEMENT"), 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_RESULT_TYPE);
        assertThatThrownBy(() -> normalizer.normalize("grace", List.of(" "), 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_RESULT_TYPE);
    }

    @Test
    void rejectsNullAndOutOfRangeAndEmptyTypeValues() {
        assertThatThrownBy(() -> normalizer.normalize(null, null, 5, 0, false))
                .isInstanceOf(SearchException.class);
        assertThatThrownBy(() -> normalizer.normalize("grace", null, -1, 0, false))
                .isInstanceOf(SearchException.class);
        assertThatThrownBy(() -> normalizer.normalize("grace", java.util.Arrays.asList((String) null), 5, 0, false))
                .isInstanceOf(SearchException.class);
        assertThatThrownBy(() -> normalizer.normalize("grace", List.of(""), 5, 0, false))
                .isInstanceOf(SearchException.class);
        assertThat(normalizer.normalize("grace", List.of("church,"), 5, 0, false).types())
                .containsExactly(SearchEntityType.CHURCH);
    }

    @Test
    void rejectsPagesOutsideTheElasticsearchResultWindow() {
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 5, -1, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_LIMIT);
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 5, 2000, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_LIMIT);
        assertThat(normalizer.normalize("grace", null, 5, 1999, false).page()).isEqualTo(1999);
    }

    @Test
    void rejectsBlankAndMalformedRequests() {
        assertThatThrownBy(() -> normalizer.normalize("   ", null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_QUERY);
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 0, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_LIMIT);
        assertThatThrownBy(() -> normalizer.normalize("grace", List.of("UNKNOWN"), 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_RESULT_TYPE);
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 5, -1, false))
                .isInstanceOf(SearchException.class);
    }

    @Test
    void rejectsPagesBeyondTheMaximumPageAndEmptyCandidateValues() {
        assertThatThrownBy(() -> normalizer.normalize("grace", null, 5, SearchQueryNormalizer.MAX_PAGE + 1, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_LIMIT);
        assertThatThrownBy(() -> normalizer.normalize("grace", List.of(" ,"), 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.INVALID_RESULT_TYPE);
    }

    @Test
    void emptyTypeListDefaultsToAllTypes() {
        assertThat(normalizer.normalize("grace", List.of(), 5, 0, false).types())
                .containsExactlyInAnyOrder(SearchEntityType.CHURCH, SearchEntityType.MEMBER);
    }

    @Test
    void parsesRequestedTypesAndDefaultsToAllTypes() {
        assertThat(normalizer.normalize("grace", List.of("church,member"), 5, 0, false).types())
                .containsExactlyInAnyOrder(SearchEntityType.CHURCH, SearchEntityType.MEMBER);
        assertThat(normalizer.normalize("grace", null, 5, 0, false).types())
                .containsExactlyInAnyOrder(SearchEntityType.CHURCH, SearchEntityType.MEMBER);
    }
}
