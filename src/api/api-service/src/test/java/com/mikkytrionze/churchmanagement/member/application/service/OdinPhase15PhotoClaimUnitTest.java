package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Phase 15 Odin unit pins for the photo idempotency ledger claim (T185).
 *
 * <p>The losing branch of the {@code uq_member_photo_idem_key} race is
 * unreachable sequentially (the stripe lock plus the persisted replay check
 * always wins first), so it is pinned with mocked persistence: the loser
 * re-reads the winner, deletes its own duplicate row, and answers the first
 * {@code photoId}. A winner that no longer carries the key's token (pre-ledger
 * residue) heals the mapping instead of returning another key's photo,
 * preserving the T103 ambiguous-cohort acceptance.
 */
@ExtendWith(MockitoExtension.class)
class OdinPhase15PhotoClaimUnitTest {

    private static final String TOKEN = "idem-abc123";

    @Mock JdbcTemplate jdbcTemplate;

    private final MemberMediaService mediaService = new MemberMediaService();

    @Test
    void claimInsertsAndReturnsOwnAsset() {
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-new", 10L, TOKEN);
        assertThat(won).isEqualTo(10L);
        verify(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-new"), eq(10L), any());
    }

    @Test
    void claimDuplicateReturnsTokenWinnerAndDeletesLoserRow() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-race"),
                        eq(11L), any());
        doReturn(List.of(9L)).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-race"));
        doReturn(List.of("churches/1/members/2/photos/" + TOKEN + "/passport.jpg"))
                .when(jdbcTemplate).queryForList(anyString(), eq(String.class), eq(9L));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-race", 11L, TOKEN);
        assertThat(won).isEqualTo(9L);
        verify(jdbcTemplate).update(eq("DELETE FROM member_media_assets WHERE id = ?"), eq(11L));
    }

    @Test
    void claimDuplicateWithOwnAssetReturnsOwnWithoutDelete() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-backfill"),
                        eq(12L), any());
        doReturn(List.of(12L)).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-backfill"));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-backfill", 12L, TOKEN);
        assertThat(won).isEqualTo(12L);
        verify(jdbcTemplate, never()).update(eq("DELETE FROM member_media_assets WHERE id = ?"),
                eq(12L));
    }

    @Test
    void claimDuplicateWithoutWinnerReturnsOwn() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-gone"),
                        eq(13L), any());
        doReturn(List.of()).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-gone"));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-gone", 13L, TOKEN);
        assertThat(won).isEqualTo(13L);
    }

    @Test
    void claimDuplicateWithUntokenedWinner_healsLedgerAndReturnsOwn() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-legacy"),
                        eq(14L), any());
        doReturn(List.of(10L)).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-legacy"));
        doReturn(List.of("churches/1/members/2/photos/photo-legacy-xyz/passport.jpg"))
                .when(jdbcTemplate).queryForList(anyString(), eq(String.class), eq(10L));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-legacy", 14L, TOKEN);
        assertThat(won).isEqualTo(14L);
        verify(jdbcTemplate).update(eq("UPDATE member_photo_idempotency_keys SET asset_id = ?"
                        + " WHERE church_id = ? AND owner_member_id = ? AND idempotency_key = ?"),
                eq(14L), eq(1L), eq(2L), eq("key-legacy"));
        verify(jdbcTemplate, never()).update(eq("DELETE FROM member_media_assets WHERE id = ?"),
                eq(14L));
    }

    @Test
    void claimDuplicateWithMissingWinnerRow_healsLedgerAndReturnsOwn() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-missing"),
                        eq(15L), any());
        doReturn(List.of(10L)).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-missing"));
        doReturn(List.of()).when(jdbcTemplate).queryForList(anyString(), eq(String.class), eq(10L));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-missing", 15L, TOKEN);
        assertThat(won).isEqualTo(15L);
    }

    @Test
    void claimDuplicateWithNullWinnerReference_healsLedgerAndReturnsOwn() {
        doThrow(new DataIntegrityViolationException("uq_member_photo_idem_key"))
                .when(jdbcTemplate).update(anyString(), eq(1L), eq(2L), eq("key-nullref"),
                        eq(16L), any());
        doReturn(List.of(10L)).when(jdbcTemplate).queryForList(anyString(), eq(Long.class),
                eq(1L), eq(2L), eq("key-nullref"));
        doReturn(Collections.singletonList(null)).when(jdbcTemplate)
                .queryForList(anyString(), eq(String.class), eq(10L));
        Long won = mediaService.claimPhotoKey(jdbcTemplate, 1L, 2L, "key-nullref", 16L, TOKEN);
        assertThat(won).isEqualTo(16L);
    }
}
