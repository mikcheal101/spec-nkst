package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class SecurityUtils {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final UserChurchScopeRepository userChurchScopeRepository;

    public boolean isSuperAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority()) || "SUPER_ADMIN".equals(a.getAuthority()));
    }

    public Member getCurrentMemberOrNull() {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return null;
            String identifier = auth.getName();
            Member member = memberRepository.findByIdentifier(identifier).orElse(null);
            if (member != null) return member;
            Object details = auth.getDetails();
            if (details instanceof Map<?, ?> map) {
                Object uidObj = map.get("uid");
                Long uid = uidObj instanceof Number n ? n.longValue() : null;
                if (uid != null) return memberRepository.findByUserId(uid).orElse(null);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public Long getCurrentUserIdOrNull() {
        Member member = getCurrentMemberOrNull();
        return member == null ? null : member.getUserId();
    }

    public boolean hasChurchScope(Long churchId) {
        return hasChurchScope(churchId, false);
    }

    public boolean hasChurchScope(Long churchId, boolean includeDescendants) {
        try {
            if (churchId == null) return false;
            if (isSuperAdmin()) return true;
            Member member = getCurrentMemberOrNull();
            if (member == null || member.getUserId() == null) return false;
            if (userChurchScopeRepository.existsByUserIdAndChurchId(member.getUserId(), churchId)) return true;
            if (!includeDescendants) return false;
            return isWithinAdministeredHierarchy(member.getUserId(), churchId);
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isWithinAdministeredHierarchy(Long userId, Long targetChurchId) {
        if (userId == null || targetChurchId == null) return false;
        Set<Long> managedParentIds = new HashSet<>();
        userChurchScopeRepository.findByUserId(userId).forEach(s -> {
            if (s.getChurch() != null && s.getChurch().getId() != null) managedParentIds.add(s.getChurch().getId());
        });
        if (managedParentIds.isEmpty()) return false;
        Long current = targetChurchId;
        Set<Long> seen = new HashSet<>();
        while (current != null && seen.add(current)) {
            if (managedParentIds.contains(current)) return true;
            Church church = churchRepository.findById(current).orElse(null);
            if (church == null || church.getParentChurch() == null) return false;
            current = church.getParentChurch().getId();
        }
        return false;
    }

    public boolean canManageSubChurchTarget(Long targetChurchId) {
        if (targetChurchId == null) return false;
        if (isSuperAdmin()) return true;
        Member member = getCurrentMemberOrNull();
        if (member == null || member.getUserId() == null) return false;
        if (userChurchScopeRepository.existsByUserIdAndChurchId(member.getUserId(), targetChurchId)) {
            // Explicitly scoped church: allow only if it is a sub-church target, not managed parent assignment target
            Church target = churchRepository.findById(targetChurchId).orElse(null);
            return target != null && target.getParentChurch() != null;
        }
        Church target = churchRepository.findById(targetChurchId).orElse(null);
        if (target == null || target.getParentChurch() == null) return false;
        return isWithinAdministeredHierarchy(member.getUserId(), targetChurchId);
    }

    public void assertChurchScope(Long churchId) {
        if (!hasChurchScope(churchId, true)) throw new AccessDeniedException("Church scope denied");
    }

    public boolean canManageParentForCreate(Long parentChurchId) {
        if (parentChurchId == null) return false;
        if (isSuperAdmin()) return true;
        Member member = getCurrentMemberOrNull();
        if (member == null || member.getUserId() == null) return false;
        return hasChurchScope(parentChurchId, true);
    }

    public void assertCanManageParentForCreate(Long parentChurchId) {
        if (!canManageParentForCreate(parentChurchId)) throw new AccessDeniedException("Church scope denied");
    }

    public void assertCanManageSubChurchTarget(Long targetChurchId) {
        if (!canManageSubChurchTarget(targetChurchId)) throw new AccessDeniedException("Church scope denied");
    }

    public Church getLoggedInUserChurch() throws ResourceNotFoundException {
        try {
            String identifier = SecurityContextHolder.getContext().getAuthentication().getName();

            Long churchId = memberRepository.findChurchIdByIdentifier(identifier)
                    .orElseThrow(() -> new ResourceNotFoundException("User church not found"));

            return churchRepository.findById(churchId)
                    .orElseThrow(() -> new ResourceNotFoundException("User church not found"));

        } catch (NullPointerException e) {
            throw new ResourceNotFoundException(e.getMessage());
        } catch (Exception e) {
            throw new ResourceNotFoundException(e.getMessage());
        }
    }

    public Member getLoggedInUser() throws ResourceNotFoundException {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) throw new ResourceNotFoundException("Authentication context is missing");
            String identifier = auth.getName();

            var byIdentifier = memberRepository.findByIdentifier(identifier);
            if (byIdentifier.isPresent()) return byIdentifier.get();

            Object details = auth.getDetails();
            if (details instanceof Map<?, ?> map) {
                Object uidObj = map.get("uid");
                Long uid = uidObj instanceof Number n ? n.longValue() : null;
                if (uid != null) {
                    var byUserId = memberRepository.findByUserId(uid);
                    if (byUserId.isPresent()) return byUserId.get();
                }
            }

            throw new ResourceNotFoundException("Authenticated user not found");
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (NullPointerException e) {
            throw new ResourceNotFoundException("Authentication context is missing");
        } catch (Exception e) {
            throw new ResourceNotFoundException(e.getMessage());
        }
    }
}
