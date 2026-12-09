package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.application.mapper.ChurchMapper;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.search.application.ChurchAncestry;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.test.util.ReflectionTestUtils;

/** Round-5 push: delete/outbox, mapper, audit, cache and ancestry misses. */
@ExtendWith(MockitoExtension.class)
class CovPushChurchRound5DeleteMapperCacheTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchCreateAuditService churchCreateAuditService;
    @Mock private ChurchResponseCache churchResponseCache;
    @Mock private SearchOutboxService searchOutboxService;
    @Mock private AuditLogRepository auditLogRepository;

    private ChurchServiceImpl service;

    @BeforeEach
    void setUp() {
        MDC.clear();
        service = new ChurchServiceImpl(churchRepository, securityUtils, churchCreateAuditService, churchResponseCache);
    }

    @Test
    void deleteNullId_throwsChurchIdRequired() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.deleteChurch(null));
        assertEquals("Church Id is required!", ex.getMessage());
        verify(churchRepository, never()).save(any(Church.class));
    }

    @Test
    void delete_enqueuesDeleteWithUpdatedAtVersion() {
        Church saved = Church.builder().id(1L).name("C").address("A").build();
        saved.setUpdatedAt(LocalDateTime.of(2024, 5, 1, 10, 0));
        saved.setCreatedAt(LocalDateTime.of(2024, 4, 1, 10, 0));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(saved));
        when(churchRepository.save(any(Church.class))).thenReturn(saved);
        ReflectionTestUtils.setField(service, "searchOutboxService", searchOutboxService);

        service.deleteChurch(1L);

        assertTrue(saved.isDeleted());
        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(searchOutboxService).enqueueDelete(eq(SearchEntityType.CHURCH), eq(1L), version.capture(), isNull());
        assertEquals(saved.getUpdatedAt().toInstant(ZoneOffset.UTC).toEpochMilli(), version.getValue());
    }

    @Test
    void delete_enqueuesDeleteWithCreatedAtVersionWhenUpdatedAtMissing() {
        Church saved = Church.builder().id(1L).name("C").address("A").build();
        saved.setUpdatedAt(null);
        saved.setCreatedAt(LocalDateTime.of(2023, 1, 2, 3, 4, 5));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(saved));
        when(churchRepository.save(any(Church.class))).thenReturn(saved);
        ReflectionTestUtils.setField(service, "searchOutboxService", searchOutboxService);

        service.deleteChurch(1L);

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(searchOutboxService).enqueueDelete(eq(SearchEntityType.CHURCH), eq(1L), version.capture(), isNull());
        assertEquals(saved.getCreatedAt().toInstant(ZoneOffset.UTC).toEpochMilli(), version.getValue());
    }

    @Test
    void delete_enqueuesDeleteWithSystemTimeWhenNoTimestamps() {
        Church saved = Church.builder().id(1L).name("C").address("A").build();
        saved.setUpdatedAt(null);
        saved.setCreatedAt(null);
        when(churchRepository.findById(1L)).thenReturn(Optional.of(saved));
        when(churchRepository.save(any(Church.class))).thenReturn(saved);
        ReflectionTestUtils.setField(service, "searchOutboxService", searchOutboxService);

        service.deleteChurch(1L);

        ArgumentCaptor<Long> version = ArgumentCaptor.forClass(Long.class);
        verify(searchOutboxService).enqueueDelete(eq(SearchEntityType.CHURCH), eq(1L), version.capture(), isNull());
        assertTrue(version.getValue() >= 0);
    }

    @Test
    void toDTO_nullSubChurches_mapsEmpty() {
        Church church = Church.builder().id(1L).name("M").address("A").build();
        church.setSubChurches(null);

        var dto = ChurchMapper.toDTO(church, true);

        assertNotNull(dto);
        assertTrue(dto.getSubChurches().isEmpty());
    }

    @Test
    void toDTO_nullPastors_mapsEmpty() {
        Church church = Church.builder().id(1L).name("M").address("A").build();
        church.setPastors(null);

        var dto = ChurchMapper.toDTO(church, true);

        assertNotNull(dto);
        assertTrue(dto.getPastors().isEmpty());
    }

    @Test
    void toResponse_nullPastors_mapsEmpty() {
        Church church = Church.builder().id(1L).name("M").address("A").build();
        church.setPastors(null);

        ChurchResponse response = ChurchMapper.toResponse(church);

        assertNotNull(response);
        assertTrue(response.getPastors().isEmpty());
    }

    @Test
    void toResponse_nullSubChurches_mapsEmpty() {
        Church church = Church.builder().id(1L).name("M").address("A").build();
        church.setSubChurches(null);

        ChurchResponse response = ChurchMapper.toResponse(church);

        assertNotNull(response);
        assertTrue(response.getSubChurches().isEmpty());
    }

    @Test
    void auditRecord_fullIds_mapsResourceAndAfterJson() {
        ChurchCreateAuditService audit = new ChurchCreateAuditService(auditLogRepository);

        audit.record(new ChurchCreateAuditService.ChurchCreateAudit(5L, 7L, "SUCCESS", null, 9L, "c-1"));

        AuditLogEntity saved = capturedEntity();
        assertEquals("5", saved.getResourceId());
        assertEquals("{\"parentChurchId\":7}", saved.getAfterJson());
        assertEquals(9L, saved.getActorUserId());
        assertEquals("9", saved.getActorUsername());
        assertEquals("SUBCHURCH_CREATE", saved.getAction());
        assertEquals("CHURCH", saved.getResourceType());
        assertEquals("SUCCESS", saved.getOutcome());
        assertNull(saved.getReasonCode());
        assertEquals("c-1", saved.getCorrelationId());
        assertFalse(saved.getId().isBlank());
        assertNotNull(saved.getOccurredAt());
    }

    @Test
    void auditRecord_nullChurchId_usesParentId() {
        ChurchCreateAuditService audit = new ChurchCreateAuditService(auditLogRepository);

        audit.record(new ChurchCreateAuditService.ChurchCreateAudit(null, 7L, "FAILURE", "AUTHZ_FORBIDDEN", null, "c-2"));

        AuditLogEntity saved = capturedEntity();
        assertEquals("7", saved.getResourceId());
        assertEquals("{\"parentChurchId\":7}", saved.getAfterJson());
        assertEquals("unknown", saved.getActorUsername());
        assertNull(saved.getActorUserId());
    }

    @Test
    void auditRecord_nullChurchAndParent_nullResourceAndAfterJson() {
        ChurchCreateAuditService audit = new ChurchCreateAuditService(auditLogRepository);

        audit.record(new ChurchCreateAuditService.ChurchCreateAudit(null, null, "FAILURE", "VALIDATION_FAILED", null, "c-3"));

        AuditLogEntity saved = capturedEntity();
        assertNull(saved.getResourceId());
        assertNull(saved.getAfterJson());
        assertEquals("VALIDATION_FAILED", saved.getReasonCode());
    }

    @Test
    void auditRecord_churchOnly_nullAfterJson() {
        ChurchCreateAuditService audit = new ChurchCreateAuditService(auditLogRepository);

        audit.record(new ChurchCreateAuditService.ChurchCreateAudit(8L, null, "SUCCESS", null, 3L, "c-4"));

        AuditLogEntity saved = capturedEntity();
        assertEquals("8", saved.getResourceId());
        assertNull(saved.getAfterJson());
        assertEquals("3", saved.getActorUsername());
    }

    @Test
    void cacheLoad_nullId_throws() {
        ChurchResponseCache cache = new ChurchResponseCache(churchRepository);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> cache.load(null));
        assertEquals("Church Id is required!", ex.getMessage());
    }

    @Test
    void cacheLoad_missing_throwsNotFound() {
        ChurchResponseCache cache = new ChurchResponseCache(churchRepository);
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> cache.load(99L));
        assertTrue(ex.getMessage().contains("99"));
    }

    @Test
    void cacheLoad_found_mapsResponse() {
        ChurchResponseCache cache = new ChurchResponseCache(churchRepository);
        when(churchRepository.findById(1L)).thenReturn(Optional.of(Church.builder().id(1L).name("Cached").address("A").build()));

        ChurchResponse response = cache.load(1L);

        assertEquals(1L, response.getId());
        assertEquals("Cached", response.getName());
    }

    @Test
    void ancestry_nullIdAncestor_recordsNullId() {
        Church parent = Church.builder().name("P").address("A").build();
        Church child = Church.builder().id(2L).name("C").address("A").parentChurch(parent).build();

        ChurchAncestry ancestry = ChurchAncestry.fromEntity(child);

        assertNull(ancestry.parentId());
        assertEquals("P", ancestry.parentName());
        assertEquals(1, ancestry.pathIds().size());
        assertNull(ancestry.pathIds().get(0));
    }

    private AuditLogEntity capturedEntity() {
        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        return captor.getValue();
    }
}
