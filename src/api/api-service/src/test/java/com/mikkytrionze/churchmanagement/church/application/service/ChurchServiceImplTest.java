package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ChurchServiceImplTest {

    @Mock
    private ChurchRepository churchRepository;

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private ChurchCreateAuditService churchCreateAuditService;

    @Mock
    private ChurchResponseCache churchResponseCache;

    private ChurchServiceImpl churchService;

    @BeforeEach
    void setUp() {
        churchService = new ChurchServiceImpl(churchRepository, securityUtils, churchCreateAuditService, churchResponseCache);
    }

    @Test
    void shouldGetChurchById() {
        ChurchResponse cached = ChurchResponse.builder().id(1L).name("Main Church").build();

        when(churchResponseCache.load(1L)).thenReturn(cached);

        ChurchResponse result = churchService.getChurch(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("Main Church", result.getName());
        verify(securityUtils).assertChurchScope(1L);
    }

    @Test
    void getChurch_checksScopeBeforeCacheLoadSoCacheHitsCannotBypassAuthorization() {
        doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertChurchScope(1L);

        assertThrows(AccessDeniedException.class, () -> churchService.getChurch(1L));

        verify(churchResponseCache, never()).load(anyLong());
    }

    @Test
    void getChurch_hasNoCacheAnnotationBecauseAuthorizationPrecedesCacheLookup() throws Exception {
        assertNull(ChurchServiceImpl.class.getMethod("getChurch", Long.class)
                .getAnnotation(org.springframework.cache.annotation.Cacheable.class));
        assertNotNull(ChurchResponseCache.class.getMethod("load", Long.class)
                .getAnnotation(org.springframework.cache.annotation.Cacheable.class));
    }

    @Test
    void getChurch_realCacheHitCannotBypassScopeForSecondPrincipal() {
        Church church = Church.builder().id(1L).name("Cached Church").build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));

        CacheManager cacheManager = new ConcurrentMapCacheManager("churches");
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(CacheManager.class, () -> cacheManager);
            context.registerBean(ChurchRepository.class, () -> churchRepository);
            context.registerBean(ChurchResponseCache.class);
            context.register(CacheProxyConfig.class);
            context.refresh();

            ChurchServiceImpl cacheAwareService = new ChurchServiceImpl(
                    churchRepository, securityUtils, churchCreateAuditService, context.getBean(ChurchResponseCache.class));

            ChurchResponse firstPrincipalRead = cacheAwareService.getChurch(1L);
            ChurchResponse secondReadBySamePrincipal = cacheAwareService.getChurch(1L);

            assertEquals(1L, firstPrincipalRead.getId());
            assertEquals("Cached Church", firstPrincipalRead.getName());
            assertEquals(1L, secondReadBySamePrincipal.getId());
            assertEquals("Cached Church", secondReadBySamePrincipal.getName());
            assertEquals(firstPrincipalRead, secondReadBySamePrincipal);
            verify(churchRepository, times(1)).findById(1L);

            Cache.ValueWrapper cached = cacheManager.getCache("churches").get(1L);
            assertNotNull(cached);
            assertEquals("Cached Church", ((ChurchResponse) cached.get()).getName());

            doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertChurchScope(1L);

            AccessDeniedException denied = assertThrows(AccessDeniedException.class,
                    () -> cacheAwareService.getChurch(1L));
            assertEquals("Church scope denied", denied.getMessage());
            verify(securityUtils, times(3)).assertChurchScope(1L);
            verify(churchRepository, times(1)).findById(1L);
            assertEquals("Cached Church", ((ChurchResponse) cacheManager.getCache("churches").get(1L).get()).getName());
        }
    }

    @Test
    void createAndUpdateChurchUseAllEntriesCacheEvictionAndUpdateDoesNotCachePut() throws Exception {
        CacheEvict createEvict = ChurchServiceImpl.class.getMethod("createChurch", ChurchRequest.class)
                .getAnnotation(CacheEvict.class);
        CacheEvict updateEvict = ChurchServiceImpl.class.getMethod("updateChurch", Long.class, ChurchRequest.class)
                .getAnnotation(CacheEvict.class);

        assertNotNull(createEvict);
        assertNotNull(updateEvict);
        assertTrue(createEvict.allEntries());
        assertTrue(updateEvict.allEntries());
        assertFalse(createEvict.beforeInvocation());
        assertFalse(updateEvict.beforeInvocation());
        assertNull(ChurchServiceImpl.class.getMethod("updateChurch", Long.class, ChurchRequest.class)
                .getAnnotation(CachePut.class));
    }

    @Test
    void createChurch_evictsWarmChurchCacheEntries() {
        Church warm = Church.builder().id(7L).name("WARM").build();
        Church saved = Church.builder().id(7L).name("CREATED").build();
        when(churchRepository.findById(7L)).thenReturn(Optional.of(warm));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParent(isNull(), anyString())).thenReturn(false);
        when(churchRepository.saveAndFlush(any(Church.class))).thenReturn(saved);

        CacheManager cacheManager = new ConcurrentMapCacheManager("churches");
        try (AnnotationConfigApplicationContext context = cacheContext(cacheManager)) {
            ChurchServiceImpl cacheAwareService = context.getBean(ChurchServiceImpl.class);

            cacheAwareService.getChurch(7L);
            assertNotNull(cacheManager.getCache("churches").get(7L));

            ChurchResponse created = cacheAwareService.createChurch(
                    ChurchRequest.builder().name("Created").address("Address").build());

            assertEquals(7L, created.getId());
            assertNull(cacheManager.getCache("churches").get(7L));
        }
    }

    @Test
    void updateChurch_evictsWarmChurchCacheEntries() {
        Church existing = Church.builder().id(1L).name("OLD").address("Old").build();
        Church updated = Church.builder().id(1L).name("UPDATED").address("New").build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("Updated"), eq(1L)))
                .thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenReturn(updated);

        CacheManager cacheManager = new ConcurrentMapCacheManager("churches");
        try (AnnotationConfigApplicationContext context = cacheContext(cacheManager)) {
            ChurchServiceImpl cacheAwareService = context.getBean(ChurchServiceImpl.class);

            cacheAwareService.getChurch(1L);
            assertNotNull(cacheManager.getCache("churches").get(1L));

            ChurchResponse result = cacheAwareService.updateChurch(1L,
                    ChurchRequest.builder().name("Updated").address("New").build());

            assertEquals("UPDATED", result.getName());
            assertNull(cacheManager.getCache("churches").get(1L));
        }
    }

    @Test
    void reparentChurch_evictsWarmChurchCacheEntries() {
        Church oldParent = Church.builder().id(10L).name("OLD PARENT").build();
        Church newParent = Church.builder().id(20L).name("NEW PARENT").build();
        Church existing = Church.builder().id(1L).name("OLD").address("Old").parentChurch(oldParent).build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(churchRepository.findById(20L)).thenReturn(Optional.of(newParent));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParentExcludingId(eq(20L), eq("Reparented"), eq(1L)))
                .thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CacheManager cacheManager = new ConcurrentMapCacheManager("churches");
        try (AnnotationConfigApplicationContext context = cacheContext(cacheManager)) {
            ChurchServiceImpl cacheAwareService = context.getBean(ChurchServiceImpl.class);

            cacheAwareService.getChurch(1L);
            assertNotNull(cacheManager.getCache("churches").get(1L));

            cacheAwareService.updateChurch(1L, ChurchRequest.builder()
                    .name("Reparented").address("New").parentChurchId(20L).build());

            assertNull(cacheManager.getCache("churches").get(1L));
            assertEquals(20L, existing.getParentChurch().getId());
        }
    }

    @Test
    void shouldThrowNotFoundExceptionWhenChurchNotFound() {
        when(churchResponseCache.load(99L)).thenThrow(new ResourceNotFoundException("Church not found: 99"));

        assertThrows(ResourceNotFoundException.class, () -> churchService.getChurch(99L));
    }

    @Test
    void shouldThrowExceptionWhenGetChurchWithNullId() {
        assertThrows(IllegalArgumentException.class, () -> churchService.getChurch(null));

        verifyNoInteractions(churchResponseCache);
    }

    @Test
    void shouldGetAllChurches() {
        String mainChurch = "Main Church";
        Church church = Church.builder()
                .id(1L)
                .name(mainChurch)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Church> churchPage = new PageImpl<>(List.of(church));

        when(churchRepository.findAll(pageable)).thenReturn(churchPage);
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        Page<ChurchResponse> result = churchService.getChurches(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals(mainChurch, result.getContent().getFirst().getName());
        verify(churchRepository).findAll(pageable);
        verify(securityUtils, never()).getScopedChurchIds();
    }

    @Test
    void getChurches_nonSuperAdminQueriesRepositoryWithScopedIdsBeforePagination() {
        PageRequest pageable = PageRequest.of(0, 20);
        Church scopedOne = Church.builder().id(2L).name("SCOPED A").build();
        Church scopedTwo = Church.builder().id(5L).name("SCOPED B").build();
        Set<Long> scopedIds = Set.of(2L, 5L);

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scopedIds);
        when(churchRepository.findByIdIn(eq(scopedIds), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(scopedOne, scopedTwo), pageable, 2));

        Page<ChurchResponse> result = churchService.getChurches(pageable);

        assertEquals(2, result.getTotalElements());
        assertEquals(List.of(2L, 5L), result.getContent().stream().map(ChurchResponse::getId).sorted().toList());
        verify(churchRepository).findByIdIn(scopedIds, pageable);
        verify(churchRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void getChurches_nonSuperAdminWithoutScopedIdsReturnsEmptyPage() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        Page<ChurchResponse> result = churchService.getChurches(pageable);

        assertEquals(0, result.getTotalElements());
        assertTrue(result.getContent().isEmpty());
        verify(churchRepository, never()).findAll(any(Pageable.class));
        verify(churchRepository, never()).findByIdIn(any(), any(Pageable.class));
    }

    @Test
    void shouldCreateChurchWithoutParent() {
        ChurchRequest request = ChurchRequest.builder()
                .name("New Church")
                .address("456 Oak St")
                .build();

        Church savedChurch = Church.builder()
                .id(1L)
                .name("NEW CHURCH")
                .address("456 Oak St")
                .build();

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParent(isNull(), anyString())).thenReturn(false);
        when(churchRepository.saveAndFlush(any(Church.class))).thenReturn(savedChurch);

        ChurchResponse result = churchService.createChurch(request);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("NEW CHURCH", result.getName());
        assertEquals("456 Oak St", result.getAddress());
    }

    @Test
    void shouldCreateChurchWithParent() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Child Church")
                .address("789 Pine St")
                .parentChurchId(1L)
                .build();

        Church parentChurch = Church.builder().id(1L).name("Parent Church").build();
        Church savedChurch = Church.builder()
                .id(2L)
                .name("CHILD CHURCH")
                .address("789 Pine St")
                .parentChurch(parentChurch)
                .build();

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parentChurch));
        when(churchRepository.existsDuplicateNameInParent(eq(1L), anyString())).thenReturn(false);
        when(churchRepository.saveAndFlush(any(Church.class))).thenReturn(savedChurch);

        ChurchResponse result = churchService.createChurch(request);

        assertNotNull(result);
        assertEquals(2L, result.getId());
    }

    @Test
    void shouldUpdateChurch() {
        Long churchId = 1L;
        ChurchRequest request = ChurchRequest.builder()
                .name("Updated Church")
                .address("321 New St")
                .build();

        Church existingChurch = Church.builder()
                .id(churchId)
                .name("OLD CHURCH")
                .address("Old Address")
                .build();

        Church updatedChurch = Church.builder()
                .id(churchId)
                .name("UPDATED CHURCH")
                .address("321 New St")
                .build();

        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("Updated Church"), eq(churchId))).thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenReturn(updatedChurch);

        ChurchResponse result = churchService.updateChurch(churchId, request);

        assertNotNull(result);
        assertEquals("UPDATED CHURCH", result.getName());
        assertEquals("321 New St", result.getAddress());
    }

    @Test
    void shouldThrowDataIntegrityViolationOnDuplicateName() {
        Long churchId = 1L;
        ChurchRequest request = ChurchRequest.builder()
                .name("Existing Church")
                .address("Addr")
                .build();

        Church existingChurch = Church.builder()
                .id(churchId)
                .name("OLD CHURCH")
                .address("Old Addr")
                .build();

        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("Existing Church"), eq(churchId))).thenReturn(true);

        assertThrows(com.mikkytrionze.churchmanagement.shared.exception.ConflictException.class,
                () -> churchService.updateChurch(churchId, request));
    }

    @Test
    void shouldAllowUpdateWhenNameUnchanged() {
        Long churchId = 1L;
        ChurchRequest request = ChurchRequest.builder()
                .name("Same Church")
                .address("New Address")
                .build();

        Church existingChurch = Church.builder()
                .id(churchId)
                .name("SAME CHURCH")
                .address("Old Address")
                .build();

        Church updatedChurch = Church.builder()
                .id(churchId)
                .name("SAME CHURCH")
                .address("New Address")
                .build();

        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.save(any(Church.class))).thenReturn(updatedChurch);

        ChurchResponse result = churchService.updateChurch(churchId, request);

        assertNotNull(result);
        assertEquals("SAME CHURCH", result.getName());
        assertEquals("New Address", result.getAddress());
    }

    @Test
    void shouldUpdateChurchWithNewParent() {
        Long churchId = 1L;
        Long newParentId = 20L;
        Church parent = Church.builder().id(newParentId).name("New Parent").build();
        ChurchRequest request = ChurchRequest.builder()
                .name("Updated Church")
                .address("321 New St")
                .parentChurchId(newParentId)
                .build();

        Church existingParent = Church.builder().id(10L).name("Old Parent").build();
        Church existingChurch = Church.builder()
                .id(churchId)
                .name("OLD CHURCH")
                .address("Old Address")
                .parentChurch(existingParent)
                .build();

        Church updatedChurch = Church.builder()
                .id(churchId)
                .name("UPDATED CHURCH")
                .address("321 New St")
                .parentChurch(parent)
                .build();

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.findById(newParentId)).thenReturn(Optional.of(parent));
        when(churchRepository.existsDuplicateNameInParentExcludingId(eq(newParentId), eq("Updated Church"), eq(churchId))).thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenReturn(updatedChurch);

        ChurchResponse result = churchService.updateChurch(churchId, request);

        assertNotNull(result);
        assertEquals("UPDATED CHURCH", result.getName());
    }

    @Test
    void shouldUpdateChurchKeepingSameParent() {
        Long churchId = 1L;
        Long parentId = 10L;
        Church parent = Church.builder().id(parentId).name("Parent").build();
        ChurchRequest request = ChurchRequest.builder()
                .name("Updated Church")
                .address("321 New St")
                .parentChurchId(parentId)
                .build();

        Church existingChurch = Church.builder()
                .id(churchId)
                .name("OLD CHURCH")
                .address("Old Address")
                .parentChurch(parent)
                .build();

        Church updatedChurch = Church.builder()
                .id(churchId)
                .name("UPDATED CHURCH")
                .address("321 New St")
                .parentChurch(parent)
                .build();

        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.existsDuplicateNameInParentExcludingId(eq(parentId), eq("Updated Church"), eq(churchId))).thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenReturn(updatedChurch);

        ChurchResponse result = churchService.updateChurch(churchId, request);

        assertNotNull(result);
        assertEquals("UPDATED CHURCH", result.getName());
    }

    @Test
    void updateChurch_omittedParentIdKeepsExistingParentForNonSuperAdmin() {
        Long churchId = 1L;
        Long parentId = 10L;
        Church parent = Church.builder().id(parentId).name("Parent").build();
        Church existingChurch = Church.builder()
                .id(churchId).name("OLD CHURCH").address("Old Address").parentChurch(parent).build();
        ChurchRequest request = ChurchRequest.builder().name("Updated Church").address("New Address").build();

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.existsDuplicateNameInParentExcludingId(eq(parentId), eq("Updated Church"), eq(churchId)))
                .thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ChurchResponse result = churchService.updateChurch(churchId, request);

        assertEquals(parentId, existingChurch.getParentChurch().getId());
        assertEquals("UPDATED CHURCH", result.getName());
        verify(churchRepository, times(1)).findById(churchId);
        verify(churchRepository, never()).findById(argThat(id -> id != null && id.equals(20L)));
    }

    @Test
    void shouldUpdateChurchClearingParent() {
        Long churchId = 1L;
        Church parent = Church.builder().id(10L).name("Parent").build();
        ChurchRequest request = ChurchRequest.builder()
                .name("Updated Church")
                .address("321 New St")
                .parentChurchId(null)
                .build();

        Church existingChurch = Church.builder()
                .id(churchId)
                .name("OLD CHURCH")
                .address("Old Address")
                .parentChurch(parent)
                .build();

        Church updatedChurch = Church.builder()
                .id(churchId)
                .name("UPDATED CHURCH")
                .address("321 New St")
                .parentChurch(parent)
                .build();

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(churchId)).thenReturn(Optional.of(existingChurch));
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("Updated Church"), eq(churchId))).thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenReturn(updatedChurch);

        ChurchResponse result = churchService.updateChurch(churchId, request);

        ArgumentCaptor<Church> savedChurchCaptor = ArgumentCaptor.forClass(Church.class);
        verify(churchRepository, times(1)).save(savedChurchCaptor.capture());

        assertNotNull(result);
        assertEquals("UPDATED CHURCH", result.getName());
        assertEquals(1, savedChurchCaptor.getAllValues().size());
        assertNull(savedChurchCaptor.getValue().getParentChurch());
    }

    @Test
    void shouldSoftDeleteChurch() {
        Long churchId = 1L;
        Church church = Church.builder().id(churchId).name("To Delete").build();

        when(churchRepository.findById(churchId)).thenReturn(Optional.of(church));
        when(churchRepository.save(any(Church.class))).thenAnswer(invocation -> invocation.getArgument(0));

        churchService.deleteChurch(churchId);

        assertTrue(church.isDeleted());
        verify(churchRepository).save(church);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionOnDeleteNonExisting() {
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> churchService.deleteChurch(99L));
    }

    @Test
    void shouldFindChurchById() {
        Church church = Church.builder().id(1L).name("Main Church").build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));

        Church result = churchService.findChurchById(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
    }

    @Test
    void shouldReturnNullWhenFindChurchByIdNotFound() {
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        assertNull(churchService.findChurchById(99L));
    }

    @Test
    void createChurch_auditsDeniedParentScope() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Denied Church")
                .address("Addr")
                .parentChurchId(5L)
                .build();
        Church parent = Church.builder().id(5L).name("PARENT").status("ACTIVE").build();
        when(churchRepository.findById(5L)).thenReturn(Optional.of(parent));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.hasChurchScope(5L, true)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> churchService.createChurch(request));

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("AUTHZ_FORBIDDEN", audit.reasonCode());
        assertEquals(5L, audit.parentChurchId());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void createChurch_auditsInactiveParent() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Inactive Parent Child")
                .address("Addr")
                .parentChurchId(5L)
                .build();
        Church inactiveParent = Church.builder().id(5L).name("PARENT").status("INACTIVE").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(5L)).thenReturn(Optional.of(inactiveParent));

        assertThrows(IllegalArgumentException.class, () -> churchService.createChurch(request));

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("VALIDATION_FAILED", audit.reasonCode());
    }

    @Test
    void createChurch_auditsValidationFailure() {
        ChurchRequest request = ChurchRequest.builder()
                .name(" ")
                .address("Addr")
                .parentChurchId(7L)
                .build();

        assertThrows(IllegalArgumentException.class, () -> churchService.createChurch(request));

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("VALIDATION_FAILED", audit.reasonCode());
        assertEquals(7L, audit.parentChurchId());
    }

    @Test
    void createChurch_auditsDuplicateConflict() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Duplicate")
                .address("Addr")
                .parentChurchId(5L)
                .build();
        Church parent = Church.builder().id(5L).name("PARENT").status("ACTIVE").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(5L)).thenReturn(Optional.of(parent));
        when(churchRepository.existsDuplicateNameInParent(5L, "Duplicate")).thenReturn(true);

        assertThrows(com.mikkytrionze.churchmanagement.shared.exception.ConflictException.class,
                () -> churchService.createChurch(request));

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("SUBCHURCH_DUPLICATE", audit.reasonCode());
    }

    @Test
    void createChurch_auditsMissingParent() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Orphan")
                .address("Addr")
                .parentChurchId(99L)
                .build();
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> churchService.createChurch(request));

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("PARENT_NOT_FOUND", audit.reasonCode());
    }

    @Test
    void createChurch_auditsSuccess() {
        ChurchRequest request = ChurchRequest.builder()
                .name("Audit Success")
                .address("Addr")
                .parentChurchId(5L)
                .build();
        Church parent = Church.builder().id(5L).name("PARENT").status("ACTIVE").build();
        Church saved = Church.builder().id(6L).name("AUDIT SUCCESS").parentChurch(parent).build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(5L)).thenReturn(Optional.of(parent));
        when(churchRepository.saveAndFlush(any(Church.class))).thenReturn(saved);

        churchService.createChurch(request);

        ChurchCreateAuditService.ChurchCreateAudit audit = capturedCreateAudit();
        assertEquals("SUCCESS", audit.outcome());
        assertNull(audit.reasonCode());
        assertEquals(6L, audit.churchId());
    }

    private AnnotationConfigApplicationContext cacheContext(CacheManager cacheManager) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(CacheManager.class, () -> cacheManager);
        context.registerBean(ChurchRepository.class, () -> churchRepository);
        context.registerBean(SecurityUtils.class, () -> securityUtils);
        context.registerBean(ChurchCreateAuditService.class, () -> churchCreateAuditService);
        context.registerBean(ChurchResponseCache.class);
        context.registerBean(ChurchServiceImpl.class, () -> new ChurchServiceImpl(
                churchRepository, securityUtils, churchCreateAuditService, context.getBean(ChurchResponseCache.class)));
        context.register(CacheProxyConfig.class);
        context.refresh();
        return context;
    }

    private ChurchCreateAuditService.ChurchCreateAudit capturedCreateAudit() {
        ArgumentCaptor<ChurchCreateAuditService.ChurchCreateAudit> captor =
                ArgumentCaptor.forClass(ChurchCreateAuditService.ChurchCreateAudit.class);
        verify(churchCreateAuditService).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void shouldReturnAllSubChurches() {
        Church parentChurch = Church.builder()
                .id(1L)
                .name("Main Church")
                .address("Main Church Address")
                .subChurches(List.of(
                        Church.builder()
                                .id(2L)
                                .name("Church II")
                                .address("Church II address")
                                .build(),
                        Church.builder()
                                .id(3L)
                                .name("Church III")
                                .address("Church III address")
                                .build()
                ))
                .build();

        Page<Church> subChurchesPage = new PageImpl<>(parentChurch.getSubChurches());
        PageRequest pageRequest = PageRequest.of(0, 20);

        when(churchRepository.findByParentChurchId(1L, pageRequest)).thenReturn(subChurchesPage);

        Page<ChurchResponse> response = churchService.getSubChurches(1L, pageRequest);

        assertEquals(2L, response.getTotalElements());
        assertNotNull(response);
        assertEquals("Church II", response.getContent().getFirst().getName());
    }

    @Configuration
    @EnableCaching(proxyTargetClass = true)
    static class CacheProxyConfig {
    }
}
