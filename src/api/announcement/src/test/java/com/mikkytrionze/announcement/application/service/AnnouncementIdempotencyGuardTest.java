package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import java.sql.SQLIntegrityConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

/**
 * T199 - idempotent replay, stale-cache eviction, and duplicate mapping for
 * every constraint-violation shape.
 */
class AnnouncementIdempotencyGuardTest {

    private final AnnouncementRepository repository = mock(AnnouncementRepository.class);
    private final AnnouncementIdempotencyGuard guard = new AnnouncementIdempotencyGuard(repository);

    private static AnnouncementResponse created(Long id) {
        return AnnouncementResponse.builder().id(id).title("t").build();
    }

    @Test
    void sameKeyReplaysTheOriginalWhileTheRowExists() {
        when(repository.existsById(7L)).thenReturn(true);
        int[] calls = {0};

        AnnouncementResponse first = guard.create("k", () -> {
            calls[0]++;
            return created(7L);
        });
        AnnouncementResponse second = guard.create("k", () -> {
            calls[0]++;
            return created(8L);
        });

        assertThat(first.getId()).isEqualTo(7L);
        assertThat(second.getId()).isEqualTo(7L);
        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    void staleCacheEntryIsEvictedAndTheCreatorRunsAgain() {
        when(repository.existsById(7L)).thenReturn(false);

        guard.create("k", () -> created(7L));
        AnnouncementResponse fresh = guard.create("k", () -> created(9L));

        assertThat(fresh.getId()).isEqualTo(9L);
    }

    @Test
    void cachedEntryWithoutAnIdIsTreatedAsStale() {
        guard.create("k", () -> created(null));
        AnnouncementResponse fresh = guard.create("k", () -> created(5L));

        assertThat(fresh.getId()).isEqualTo(5L);
        verify(repository, never()).existsById(any());
    }

    @Test
    void directDataIntegrityViolationBecomesAConflict() {
        assertThatThrownBy(() -> guard.create("k", () -> {
            throw new DataIntegrityViolationException("duplicate");
        })).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Announcement already exists");
    }

    @Test
    void wrappedConstraintViolationsBecomeAConflict() {
        assertThatThrownBy(() -> guard.create("k1", () -> {
            throw new IllegalStateException(new DataIntegrityViolationException("duplicate"));
        })).isInstanceOf(ResponseStatusException.class);

        assertThatThrownBy(() -> guard.create("k2", () -> {
            throw new IllegalStateException(new ConstraintViolationException("duplicate", null, "uk"));
        })).isInstanceOf(ResponseStatusException.class);

        assertThatThrownBy(() -> guard.create("k3", () -> {
            throw new IllegalStateException(
                    new SQLIntegrityConstraintViolationException("duplicate"));
        })).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void unrelatedFailureIsRethrownUntouched() {
        RuntimeException failure = new IllegalStateException("boom");

        assertThatThrownBy(() -> guard.create("k", () -> {
            throw failure;
        })).isSameAs(failure);
    }
}
