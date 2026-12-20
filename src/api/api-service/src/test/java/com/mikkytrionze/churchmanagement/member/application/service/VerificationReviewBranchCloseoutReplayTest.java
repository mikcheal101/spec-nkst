package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Branch-closeout for the verification JSON, replay and idempotency helpers:
 * null/malformed/unknown-field tolerance, first-seen vs duplicate-key replay,
 * stale-version conflict, blank-key 400. Toward the 95% branch gate.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutReplayTest {

    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationReplay replay() {
        return new MemberVerificationReplay(jdbcTemplate, reviewKeys, statusRepository);
    }

    private MemberVerificationReviewIdempotencySupport keys() {
        return new MemberVerificationReviewIdempotencySupport(jdbcTemplate);
    }

    private static void auth(String... roles) {
        var authorities = Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, authorities));
    }

    private static MemberVerificationStatus versionRow(Long memberId, String status, int version) {
        return MemberVerificationStatus.builder().memberId(memberId).status(status)
                .effectiveAt(LocalDateTime.now().withSecond(0).withNano(0)).version(version).build();
    }

    private static Map<String, Object> storedRow(Long subject, Long church, String prior,
            String next, String reasonJson) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("actor_id", 901L);
        row.put("subject_member_id", subject);
        row.put("church_id", church);
        row.put("prior_status", prior);
        row.put("new_status", next);
        row.put("reason_text", reasonJson);
        row.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        return row;
    }

    private void stubReplayRows(List<Map<String, Object>> rows) {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(rows);
    }

    @Test
    void jsonParsingTolerance() {
        assertEquals(List.of(), MemberVerificationJson.parseJsonStringList(null));
        assertEquals(List.of(), MemberVerificationJson.parseJsonStringList("   "));
        assertEquals(List.of("a", "b"),
                MemberVerificationJson.parseJsonStringList("[\"a\",\" \",null,\"b\"]"));
        assertEquals(List.of("zzz"), MemberVerificationJson.parseJsonStringList("zzz"));
        assertEquals("[]", MemberVerificationJson.toJsonArray(null));
        assertEquals(List.of(), MemberVerificationJson.cleanTextList(null));
        List<String> dirty = new ArrayList<>(Arrays.asList(" a ", null, "  ", "b"));
        assertEquals(List.of("a", "b"), MemberVerificationJson.cleanTextList(dirty));
        assertEquals(Map.of(), MemberVerificationJson.parseEnvelope(null));
        assertEquals(Map.of(), MemberVerificationJson.parseEnvelope("  "));
        assertEquals(Map.of("note", "{oops"), MemberVerificationJson.parseEnvelope("{oops"));
        Map<String, String> parsed =
                MemberVerificationJson.parseEnvelope("{\"bogus\":123,\"reasons\":[\"a\"]}");
        assertEquals("123", parsed.get("bogus"));
        assertEquals("[\"a\"]", parsed.get("reasons"));
        assertTrue(MemberVerificationJson.envelope(null, null, null, null, 1L).contains("\"reasons\":[]"));
    }

    @Test
    void jsonScalarsAndAuditContext() {
        assertEquals(7L, MemberVerificationJson.toLong(7));
        assertNull(MemberVerificationJson.toLong("x"));
        assertNull(MemberVerificationJson.toLong(null));
        assertNull(MemberVerificationJson.parseProfileId(null));
        assertNull(MemberVerificationJson.parseProfileId("   "));
        assertEquals(42L, MemberVerificationJson.parseProfileId("42"));
        assertEquals("abc", MemberVerificationJson.parseProfileId("abc"));
        Timestamp stamp = Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0));
        assertNotNull(MemberVerificationJson.toTimestampString(stamp));
        assertNotNull(MemberVerificationJson.toTimestampString(LocalDateTime.now()));
        assertEquals("s", MemberVerificationJson.toTimestampString("s"));
        assertNull(MemberVerificationJson.toTimestampString(null));
        assertNotNull(MemberVerificationJson.effectiveNow());
        Map<String, Object> detail = new LinkedHashMap<>();
        auth("ROLE_USER", "ROLE_ADMIN");
        MemberVerificationJson.putAuditContext(detail, 5L);
        assertEquals(List.of("ROLE_ADMIN", "ROLE_USER"), detail.get("roles"));
        assertEquals("church:5", detail.get("scope"));
        SecurityContextHolder.clearContext();
        Map<String, Object> bare = new LinkedHashMap<>();
        MemberVerificationJson.putAuditContext(bare, null);
        assertEquals(List.of(), bare.get("roles"));
        assertNull(bare.get("scope"));
    }

    @Test
    void replayMissesTouchNothing() {
        assertNull(replay().replayIfCurrent(7L, "verified", "k", "pending_verification"));
        verifyNoInteractions(jdbcTemplate, reviewKeys, statusRepository);
        assertNull(replay().findReplay(7L, MemberVerificationStatus.VERIFIED, "   "));
        assertNull(replay().findReplay(7L, MemberVerificationStatus.VERIFIED, null));
        verifyNoInteractions(jdbcTemplate);
        stubReplayRows(List.of());
        assertNull(replay().findReplay(7L, MemberVerificationStatus.VERIFIED, "k"));
    }

    @Test
    void replayFirstSeenVsDuplicateAndViews() {
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.VERIFIED)).thenReturn(false);
        stubReplayRows(List.of());
        assertNull(replay().replayIfCurrent(7L, MemberVerificationStatus.VERIFIED, "k",
                MemberVerificationStatus.VERIFIED));
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.VERIFIED)).thenReturn(true);
        stubReplayRows(List.of(storedRow(7L, 1L, MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.VERIFIED, "{\"note\":\"ok\"}")));
        when(statusRepository.findById(7L))
                .thenReturn(Optional.of(versionRow(7L, MemberVerificationStatus.VERIFIED, 4)));
        Map<String, Object> duplicate = replay().replayIfCurrent(7L, MemberVerificationStatus.VERIFIED,
                "k", MemberVerificationStatus.VERIFIED);
        assertEquals(MemberVerificationStatus.VERIFIED, duplicate.get("newStatus"));
        assertEquals(901L, duplicate.get("actor"));
        assertEquals("ok", duplicate.get("note"));
        assertEquals(4, duplicate.get("version"));
        stubReplayRows(List.of(storedRow(7L, 1L, MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.REJECTED,
                "{\"reasons\":[\"id missing\"],\"correctionSteps\":[\"re-upload\"]}")));
        Map<String, Object> rejected = replay().findReplay(7L, MemberVerificationStatus.REJECTED, "k");
        assertEquals(List.of("id missing"), rejected.get("reasons"));
        assertEquals(List.of("re-upload"), rejected.get("correctionSteps"));
        assertNotNull(rejected.get("effectiveTime"));
        stubReplayRows(List.of(storedRow(7L, 1L, MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION, "{\"profileId\":\"42\"}")));
        Map<String, Object> pending =
                replay().findReplay(7L, MemberVerificationStatus.PENDING_VERIFICATION, "k");
        assertEquals(42L, pending.get("profileId"));
        assertNotNull(pending.get("submitTime"));
    }

    @Test
    void replayVersionsAndResubmitReplay() {
        assertEquals(4, replay().stampReviewVersion(new LinkedHashMap<>(),
                versionRow(7L, MemberVerificationStatus.VERIFIED, 4)).get("version"));
        assertNull(replay().stampReviewVersion(new LinkedHashMap<>(), null).get("version"));
        when(statusRepository.findById(7L)).thenReturn(
                Optional.of(versionRow(7L, MemberVerificationStatus.VERIFIED, 4)), Optional.empty());
        assertEquals(4, replay().currentVersionOf(7L));
        assertNull(replay().currentVersionOf(7L));
        assertNull(replay().currentVersionOf(null));
        Map<String, Object> view = replay().resubmitReplayView(Map.of("newStatus", "x"), 5);
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, view.get("state"));
        assertEquals(5, view.get("version"));
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.PENDING_VERIFICATION)).thenReturn(true);
        stubReplayRows(List.of(storedRow(7L, 1L, MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION, "{\"profileId\":\"42\"}")));
        when(statusRepository.findById(7L)).thenReturn(
                Optional.of(versionRow(7L, MemberVerificationStatus.PENDING_VERIFICATION, 2)));
        Map<String, Object> recorded = replay().findReviewResubmitReplay(7L, "k",
                MemberVerificationStatus.PENDING_VERIFICATION);
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, recorded.get("state"));
        assertNull(replay().findReviewResubmitReplay(7L, "k", MemberVerificationStatus.VERIFIED));
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.PENDING_VERIFICATION)).thenReturn(false);
        stubReplayRows(List.of());
        assertNull(replay().findReviewResubmitReplay(7L, "k",
                MemberVerificationStatus.PENDING_VERIFICATION));
    }

    @Test
    void idempotencyKeys() {
        assertTrue(keys().findOutcome(null).isEmpty());
        assertTrue(keys().findOutcome("   ").isEmpty());
        assertFalse(keys().isOutcome("  ", "VERIFIED"));
        assertDoesNotThrow(() -> keys().record(1L, 7L, 9L, null, "VERIFIED"));
        assertDoesNotThrow(() -> keys().record(1L, 7L, 9L, "  ", "VERIFIED"));
        verifyNoInteractions(jdbcTemplate);
        doReturn("VERIFIED").when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertEquals(Optional.of("VERIFIED"), keys().findOutcome("k"));
        assertTrue(keys().isOutcome("k", "VERIFIED"));
        assertFalse(keys().isOutcome("k", "PENDING"));
        doReturn(null).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertTrue(keys().findOutcome("k").isEmpty());
        doThrow(new BadSqlGrammarException("read", "SELECT", new SQLException("missing")))
                .when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertTrue(keys().findOutcome("k").isEmpty());
        doReturn(1).when(jdbcTemplate).update(anyString(), any(), any(), any(), any(), any(), any());
        assertDoesNotThrow(() -> keys().record(1L, 7L, 9L, "k", "VERIFIED"));
        verify(jdbcTemplate).update(anyString(), any(), any(), any(), any(), any(), any());
        DataIntegrityViolationException conflict = new DataIntegrityViolationException("taken");
        doThrow(conflict).when(jdbcTemplate).update(anyString(), any(), any(), any(), any(), any(), any());
        doReturn("VERIFIED").when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertDoesNotThrow(() -> keys().record(1L, 7L, 9L, "k", "VERIFIED"));
        doReturn(null).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertThrows(DataIntegrityViolationException.class,
                () -> keys().record(1L, 7L, 9L, "k", "VERIFIED"));
        doThrow(new BadSqlGrammarException("write", "INSERT", new SQLException("missing")))
                .when(jdbcTemplate).update(anyString(), any(), any(), any(), any(), any(), any());
        assertDoesNotThrow(() -> keys().record(1L, 7L, 9L, "k", "VERIFIED"));
    }
}
