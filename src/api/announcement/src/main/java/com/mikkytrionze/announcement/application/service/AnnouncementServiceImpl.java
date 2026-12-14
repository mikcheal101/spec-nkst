package com.mikkytrionze.announcement.application.service;

import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.request.UpdateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import com.mikkytrionze.announcement.domain.validation.AnnouncementExpiryNormalizer;
import com.mikkytrionze.announcement.domain.validation.AnnouncementRolesValidator;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.proto.church.GetChurchResponse;

import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.AuthHeaders;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import com.mikkytrionze.announcement.security.TierContext;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.errors.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnnouncementServiceImpl implements AnnouncementService {

    private final AnnouncementRepository announcementRepository;
    private final ScopeService scopeService;
    private final ChurchGrpcClient churchGrpcClient;
    private final MemberTierResolver tierResolver;
    private final TierAudienceFilter audienceFilter;
    private final CommunicantAudienceGuard audienceGuard;
    private final AnnouncementIdempotencyGuard idempotencyGuard;
    private final AnnouncementAuditWriter auditWriter;

    @Override
    @Transactional(readOnly = true)
    public Page<AnnouncementResponse> fetchAnnouncements(Pageable pageable, Authentication authentication) {
        log.info("Fetching paginated list of active announcements");
        if (scopeService.isSuperAdmin(authentication)) return pageAll(pageable);
        var allowed = scopeService.scopedChurchIds(authentication);
        if (allowed.isEmpty()) return Page.empty(pageable);
        TierContext context = tierResolver.resolve(authentication);
        if (context.revoked()) return Page.empty(pageable);
        var page = announcementRepository.findVisible(allowed,
                audienceFilter.includeTargeted(context),
                audienceFilter.includeCommunicant(context), pageable);
        var kept = audienceFilter.filterByRole(page.getContent(), authentication);
        long total = page.getTotalElements() - (page.getContent().size() - kept.size());
        return new PageImpl<>(kept.stream().map(this::mapToResponse).toList(), pageable, total);
    }

    @Override
    @Transactional(readOnly = true)
    public AnnouncementResponse findById(Long id, Authentication authentication) throws ResourceNotFoundException {
        log.info("Fetching announcement with ID: {}", id);
        var announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found with id: " + id));
        if (!scopeService.canAccessChurch(authentication, announcement.getChurchId())) throw new AccessDeniedException("Access denied");
        audienceGuard.requireVisible(announcement, authentication);
        return mapToResponse(announcement);
    }

    @Override
    @Transactional
    public AnnouncementResponse createAnnouncement(CreateAnnouncementRequest request, Authentication authentication) {
        String token = extractBearerToken();
        GetChurchResponse churchResponse = churchGrpcClient.getChurchByToken(token);
        Long churchId = churchResponse.getChurchId();
        String churchName = churchResponse.getChurchName();
        if (!scopeService.canAccessChurch(authentication, churchId)) throw new AccessDeniedException("Access denied");
        List<String> roles = AnnouncementRolesValidator.validate(request.getRolesAllowed());
        var expiresAt = AnnouncementExpiryNormalizer.normalize(request.getExpiresAt());
        String key = requestHeader("Idempotency-Key");
        if (key == null) key = "announcement:" + churchId + ":" + String.valueOf(request.getTitle()).trim();
        boolean[] created = {false};
        AnnouncementResponse response = idempotencyGuard.create(key, () -> {
            created[0] = true;
            Announcement saved = announcementRepository.save(Announcement.builder().churchId(churchId).churchName(churchName)
                    .title(request.getTitle()).content(request.getContent()).priority(request.getPriority()).rolesAllowed(roles)
                    .expiresAt(expiresAt).audience(request.getAudience() == null ? Audience.ALL : request.getAudience())
                    .eligibleStandard(Boolean.TRUE.equals(request.getEligibleStandard())).deleted(false).build());
            log.info("Successfully created announcement with ID: {} for church: {}", saved.getId(), churchId);
            return mapToResponse(saved);
        });
        auditWriter.write(new AnnouncementAuditWriter.AuditCommand(created[0] ? AnnouncementAuditWriter.Outcome.CREATED : AnnouncementAuditWriter.Outcome.DUPLICATE,
                response.getId(), churchId, authentication.getName(), authentication.getAuthorities().stream().map(a -> a.getAuthority()).toList(), null, requestHeader("X-Correlation-ID")));
        return response;
    }

    @Override
    @Transactional
    public AnnouncementResponse updateAnnouncement(Long id, UpdateAnnouncementRequest request, Authentication authentication) {
        log.info("Updating announcement with ID: {}", id);

        Announcement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found with id: " + id));
        if (!scopeService.canAccessChurch(authentication, announcement.getChurchId())) throw new AccessDeniedException("Access denied");
        announcement.setTitle(request.getTitle());
        announcement.setContent(request.getContent());
        announcement.setPriority(request.getPriority());
        if (request.getRolesAllowed() != null) announcement.setRolesAllowed(AnnouncementRolesValidator.validate(request.getRolesAllowed()));
        announcement.setExpiresAt(request.getExpiresAt());
        if (request.getAudience() != null) announcement.setAudience(request.getAudience());
        if (request.getEligibleStandard() != null) announcement.setEligibleStandard(request.getEligibleStandard());

        Announcement updatedAnnouncement = announcementRepository.save(announcement);
        log.info("Successfully updated announcement with ID: {}", updatedAnnouncement.getId());

        return mapToResponse(updatedAnnouncement);
    }

    @Override
    @Transactional
    public void deleteAnnouncement(Long id, Authentication authentication) {
        log.info("Deleting announcement with ID: {}", id);

        Announcement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found with id: " + id));
        if (!scopeService.canAccessChurch(authentication, announcement.getChurchId())) throw new AccessDeniedException("Access denied");
        announcement.setDeleted(true);
        announcementRepository.save(announcement);

        log.info("Successfully marked announcement with ID: {} as deleted", id);
    }

    private AnnouncementResponse mapToResponse(Announcement announcement) {
        return AnnouncementResponse.builder()
                .id(announcement.getId())
                .title(announcement.getTitle())
                .content(announcement.getContent())
                .priority(announcement.getPriority() == null ? Priority.LOW.name() : announcement.getPriority().name())
                .expiresAt(announcement.getExpiresAt())
                .audience(announcement.getAudience() == null ? Audience.ALL.name() : announcement.getAudience().name())
                .eligibleStandard(announcement.isEligibleStandard())
                .rolesAllowed(announcement.getRolesAllowed())
                .build();
    }

    private Page<AnnouncementResponse> pageAll(Pageable pageable) {
        return announcementRepository.findAll(pageable).map(this::mapToResponse);
    }

    private String requestHeader(String name) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String header = attributes.getRequest().getHeader(name);
            if (header != null && !header.isBlank()) return header.trim();
        }
        return null;
    }

    private String extractBearerToken() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            String bearerToken = attributes.getRequest().getHeader(AuthHeaders.AUTHORIZATION);
            if (bearerToken != null && bearerToken.startsWith(AuthHeaders.BEARER_PREFIX)) {
                return bearerToken.substring(AuthHeaders.BEARER_PREFIX_LENGTH);
            }
        }
        throw new IllegalStateException("Could not extract Bearer token from current request headers");
    }

    @Override
    @Transactional(readOnly = true)
    public long countVisible(Authentication authentication) {
        if (scopeService.isSuperAdmin(authentication)) {
            return announcementRepository.countActive();
        }
        var allowed = scopeService.scopedChurchIds(authentication);
        if (allowed.isEmpty()) {
            return 0L;
        }
        TierContext context = tierResolver.resolve(authentication);
        if (context.revoked()) return 0L;
        var all = announcementRepository.findVisible(allowed,
                audienceFilter.includeTargeted(context),
                audienceFilter.includeCommunicant(context), Pageable.unpaged());
        return all.getContent().stream().filter(a -> audienceFilter.hasRoleAccess(a, authentication)).count();
    }
}
