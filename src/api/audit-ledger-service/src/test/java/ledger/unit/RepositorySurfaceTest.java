package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import ledger.domain.AuditEvent;
import ledger.repository.AuditEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Surface test for the insert-only ledger repository (US3, SC-003, SC-004, FR-030).
 *
 * <p>The repository permits insert and read only. It exposes no update,
 * delete, remove, merge, or bulk-save method, inherits no CRUD repository,
 * and carries no modifying query. A mutating method would either rewrite
 * or erase a ledger row, so its absence is part of the immutability proof.
 */
class RepositorySurfaceTest {

    private static final Set<String> ALLOWED_METHODS = Set.of(
            "save",
            "findById",
            "findByEventId",
            "findByIdempotencyKey",
            "findTopByOrderByLedgerSequenceDesc");

    @Test
    void declaresOnlyInsertAndReadMethods() {
        Set<String> declared = Arrays.stream(AuditEventRepository.class.getDeclaredMethods())
                .filter(method -> !method.isSynthetic())
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertEquals(ALLOWED_METHODS, declared);
    }

    @Test
    void exposesNoUpdateOrDeleteMethod() {
        List<String> offending = hierarchyMethods().stream()
                .map(Method::getName)
                .filter(RepositorySurfaceTest::isMutator)
                .distinct()
                .sorted()
                .toList();

        assertTrue(offending.isEmpty(),
                () -> "mutating repository methods found: " + offending);
    }

    @Test
    void extendsOnlyTheMarkerRepository() {
        assertEquals(Set.of(Repository.class),
                Set.of(AuditEventRepository.class.getInterfaces()));
    }

    @Test
    void declaresNoModifyingQuery() {
        for (Method method : AuditEventRepository.class.getDeclaredMethods()) {
            assertNull(method.getAnnotation(Modifying.class), method.getName());
            Query query = method.getAnnotation(Query.class);
            if (query != null) {
                assertFalse(containsMutation(query.value()),
                        method.getName() + ": " + query.value());
            }
        }
    }

    @Test
    void saveAcceptsAndReturnsAuditEventSubtypes() {
        Method save = Arrays.stream(AuditEventRepository.class.getDeclaredMethods())
                .filter(method -> "save".equals(method.getName()))
                .findFirst()
                .orElseThrow();

        assertEquals(1, save.getParameterCount());
        assertTrue(AuditEvent.class.isAssignableFrom(save.getParameterTypes()[0]));
        assertTrue(AuditEvent.class.isAssignableFrom(save.getReturnType()));
    }

    private static boolean isMutator(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith("update")
                || lower.startsWith("delete")
                || lower.startsWith("remove")
                || lower.startsWith("merge")
                || lower.equals("saveall")
                || lower.contains("truncate");
    }

    private static boolean containsMutation(String query) {
        return query.toLowerCase(Locale.ROOT)
                .matches("(?s).*\\b(update|delete|truncate|replace)\\b.*");
    }

    private static Set<Method> hierarchyMethods() {
        Set<Class<?>> types = new LinkedHashSet<>();
        collectTypes(AuditEventRepository.class, types);
        Set<Method> methods = new LinkedHashSet<>();
        for (Class<?> type : types) {
            methods.addAll(Arrays.asList(type.getDeclaredMethods()));
        }
        return methods;
    }

    private static void collectTypes(Class<?> type, Set<Class<?>> types) {
        if (type == null || !types.add(type)) {
            return;
        }
        for (Class<?> parent : type.getInterfaces()) {
            collectTypes(parent, types);
        }
    }
}
