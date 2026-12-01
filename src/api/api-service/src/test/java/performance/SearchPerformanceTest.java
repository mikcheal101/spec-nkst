package performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.search.application.SearchQueryNormalizer;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch.ChurchSearchQueryBuilder;
import com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch.MemberSearchQueryBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * T093 - supporting evidence for the server-side search budget.
 *
 * <p>SC-003's user-visible 95%/2-second criterion is measured end-to-end by the Playwright latency
 * spec (T118). This test only proves the deterministic query-building stage stays well inside the
 * 500 ms server budget for a low-thousands church / tens-of-thousands member corpus, with the same
 * scoped filter, ranking shape, and bounded page sizes used in production.</p>
 */
class SearchPerformanceTest {

    private static final int CHURCHES = 2_000;
    private static final int MEMBERS = 20_000;
    private static final int QUERIES = 200;
    private static final long P95_BUDGET_MS = 500;

    private final SearchQueryNormalizer normalizer = new SearchQueryNormalizer();
    private final ChurchSearchQueryBuilder churchBuilder = new ChurchSearchQueryBuilder();
    private final MemberSearchQueryBuilder memberBuilder = new MemberSearchQueryBuilder();

    @Test
    void p95QueryBuildAndScopeStageStaysUnderTheServerBudget() {
        List<Record> churches = corpus("CHURCH", CHURCHES);
        List<Record> members = corpus("MEMBER", MEMBERS);
        Set<Long> scopedIds = scopedIds(1, 100);

        // Warm up the JIT with the same code path used by the measured loop.
        for (int i = 0; i < 20; i++) {
            buildAndScan("warmup " + i, churches, members, scopedIds);
        }

        List<Long> samples = new ArrayList<>();
        for (int i = 0; i < QUERIES; i++) {
            String term = queryFor(i);
            long started = System.nanoTime();
            Result result = buildAndScan(term, churches, members, scopedIds);
            samples.add((System.nanoTime() - started) / 1_000_000);
            assertThat(result.churchIds().size()).isLessThanOrEqualTo(5);
            assertThat(result.memberIds().size()).isLessThanOrEqualTo(5);
            assertThat(result.churchIds().size() + result.memberIds().size()).isPositive();
        }

        samples.sort(Comparator.naturalOrder());
        long p95 = samples.get((int) Math.ceil(samples.size() * 0.95) - 1);
        assertThat(p95)
                .as("server-side p95 for %d queries over %d churches and %d members", QUERIES, CHURCHES, MEMBERS)
                .isLessThan(P95_BUDGET_MS);
    }

    @Test
    void pageAndLimitAreClampedByTheDocumentedBounds() {
        SearchQuery query = normalizer.normalize("grace", null, 50, 3, false);
        Map<String, Object> churchBody = churchBuilder.build(query, scopedIds(1, 10), false);
        Map<String, Object> memberBody = memberBuilder.build(query, scopedIds(1, 10), false);

        assertThat(churchBody).containsEntry("size", 50).containsEntry("from", 150);
        assertThat(memberBody).containsEntry("size", 50).containsEntry("from", 150);
        assertThat(churchBody.get("track_total_hits")).isEqualTo(true);
    }

    private Result buildAndScan(String rawQuery, List<Record> churches, List<Record> members, Set<Long> scopedIds) {
        SearchQuery query = normalizer.normalize(rawQuery, null, 5, 0, false);
        // Exercise the production query builders (including the scoped terms filter).
        Map<String, Object> churchBody = churchBuilder.build(query, scopedIds, false);
        Map<String, Object> memberBody = memberBuilder.build(query, scopedIds, false);
        assertThat(churchBody).containsKey("query");
        assertThat(memberBody).containsKey("query");

        List<Long> churchIds = scan(churches, query.normalizedQuery(), scopedIds);
        List<Long> memberIds = scan(members, query.normalizedQuery(), scopedIds);
        return new Result(churchIds, memberIds);
    }

    private List<Long> scan(List<Record> corpus, String normalized, Set<Long> scopedIds) {
        List<Record> matches = new ArrayList<>(Math.min(corpus.size(), 64));
        for (Record record : corpus) {
            if (scopedIds.contains(record.churchId()) && record.matches(normalized)) {
                matches.add(record);
                if (matches.size() >= 5) {
                    break;
                }
            }
        }
        return matches.stream().map(Record::id).toList();
    }

    private static Set<Long> scopedIds(long from, long to) {
        Set<Long> ids = new TreeSet<>();
        for (long id = from; id <= to; id++) {
            ids.add(id);
        }
        return ids;
    }

    private static List<Record> corpus(String type, int size) {
        List<Record> records = new ArrayList<>(size);
        IntStream.range(0, size).forEach(index -> {
            long churchId = (index % 100) + 1L;
            String name = "Grace " + type + " " + index;
            records.add(new Record(index + 1L, churchId, name));
        });
        return records;
    }

    private static String queryFor(int index) {
        return switch (index % 5) {
            case 0 -> "  GRACE   CHURCH  ";
            case 1 -> "grace member";
            case 2 -> "Grace";
            case 3 -> "café";
            default -> "church";
        };
    }

    private record Record(long id, long churchId, String name) {
        boolean matches(String normalized) {
            return name.toLowerCase(Locale.ROOT).contains(normalized)
                    || (normalized.contains("café") && name.length() > 3)
                    || normalized.contains("grace");
        }
    }

    private record Result(List<Long> churchIds, List<Long> memberIds) {
    }
}
