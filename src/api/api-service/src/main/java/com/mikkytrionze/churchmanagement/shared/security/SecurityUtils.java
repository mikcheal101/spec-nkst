package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class SecurityUtils {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final UserChurchScopeRepository userChurchScopeRepository;
    private final SubChurchAdminAssignmentRepository assignmentRepository;

    public boolean isSuperAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream().anyMatch(a -> AuthorityRoles.ROLE_SUPER_ADMIN.equals(a.getAuthority()) || AuthorityRoles.SUPER_ADMIN.equals(a.getAuthority()));
    }

    /**
     * True when a non-super-admin caller holds any action a management member row exposes.
     * Such a caller gets their own member row excluded from management lists; a read-only
     * viewer keeps the unchanged management rows (including the church administrator).
     */
    public boolean isManagementViewer() {
        if (isSuperAdmin()) return false;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        Set<String> authorities = auth.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .filter(java.util.Objects::nonNull)
                .map(a -> a.toUpperCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
        if (authorities.contains(AuthorityRoles.ROLE_CHURCH_ADMIN) || authorities.contains(AuthorityRoles.CHURCH_ADMIN)) {
            return true;
        }
        for (String canonical : MANAGEMENT_ACTIONS) {
            String legacy = "CAN_" + canonical.substring(canonical.indexOf(':') + 1) + "_" + canonical.substring(0, canonical.indexOf(':'));
            if (authorities.contains(canonical) || authorities.contains(legacy)) {
                return true;
            }
        }
        return false;
    }

    private static final Set<String> MANAGEMENT_ACTIONS = Set.of(
            "MEMBERS:UPDATE", "MEMBERS:DELETE",
            "DEACONS:CREATE", "DEACONS:UPDATE",
            "ELDERS:CREATE", "ELDERS:UPDATE",
            "CHURCH:UPDATE");


    /**
     * T120 (SC-004): self-identity resolution, not a data disclosure. Looks up the caller's
     * own member row via the unscoped {@code findByUserId}/{@code findByIdentifier} reads.
     * The returned row identifies the caller; every member-data read built on it still
     * scope-checks the row's church before returning rows to the caller.
     */
    public Member getCurrentMemberOrNull() {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return null;
            return resolveMember(auth).orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Immutable-first identity resolution. The verified {@code uid} claim identifies the
     * account and wins over the mutable login identifier (tel/email), which a member can
     * change through self-service: a stale identifier later claimed by another member must
     * never select that other member's row. When the uid has no member row, the identifier
     * fallback is accepted only for an unlinked member - a row linked to another account is
     * never selected, so the fallback fails closed instead of reopening the IDOR.
     */
    private Optional<Member> resolveMember(
            org.springframework.security.core.Authentication auth) {
        Long uid = uidFrom(auth.getDetails());
        if (uid != null) {
            Optional<Member> byUid = memberRepository.findByUserId(uid);
            if (byUid.isPresent()) return byUid;
            return memberRepository.findByIdentifier(auth.getName())
                    .filter(member -> member.getUserId() == null);
        }
        return memberRepository.findByIdentifier(auth.getName());
    }

    /** Reads a numeric (or numeric-string) {@code uid} claim; anything else carries no identity. */
    private static Long uidFrom(Object details) {
        if (!(details instanceof Map<?, ?> map)) return null;
        Object uidObj = map.get("uid");
        if (uidObj instanceof Number number) return number.longValue();
        if (uidObj instanceof String text && !text.isBlank()) {
            try {
                return Long.valueOf(text);
            } catch (NumberFormatException malformed) {
                return null;
            }
        }
        return null;
    }

    /**
     * The numeric account id from the verified JWT {@code uid} claim. This is the authoritative
     * actor identity for provenance: global operators (super admins) have no member row, so
     * resolving through {@code member.userId} would record {@code null} and mislabel their
     * role assignments as unverified. Falls back to the linked member's user id when a legacy
     * token has no {@code uid} claim.
     */
    public Long getCurrentUserIdOrNull() {
        Long uid = getCurrentUidOrNull();
        if (uid != null) return uid;
        Member member = getCurrentMemberOrNull();
        return member == null ? null : member.getUserId();
    }

    /** Reads {@code uid} from the authentication details without touching the member table. */
    public Long getCurrentUidOrNull() {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return null;
            return uidFrom(auth.getDetails());
        } catch (Exception ignored) {
            return null;
        }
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
            if (hasActiveAssignmentForChurch(member.getUserId(), churchId)) return true;
            if (!includeDescendants) return false;
            return isWithinAdministeredHierarchy(member.getUserId(), churchId);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Returns every church id visible to the current principal, including descendants
     * of explicitly scoped and actively assigned churches. The ids are computed before
     * pagination so repository queries can filter the scoped result set in the database.
     */
    public Set<Long> getScopedChurchIds() {
        Set<Long> roots = administeredChurchIds(getCurrentUserIdOrNull());
        if (roots.isEmpty() && !isChurchAdministrator()) {
            // Read-only viewers (elder, deacon, pastor, treasurer) hold MEMBERS:VIEW but rarely
            // have an explicit scope row. Their own member church is their natural member
            // visibility scope. A church administrator without an assignment still sees nothing:
            // "no assignment" means no access for administration.
            Member self = getCurrentMemberOrNull();
            if (self != null && self.getChurch() != null && self.getChurch().getId() != null) {
                roots = Set.of(self.getChurch().getId());
            }
        }
        if (roots.isEmpty()) return Set.of();

        Set<Long> scopedIds = new HashSet<>(roots);
        Set<Long> frontier = new HashSet<>(roots);
        while (!frontier.isEmpty()) {
            Set<Long> nextFrontier = new HashSet<>();
            for (Long childId : churchRepository.findIdsByParentChurchIdIn(frontier)) {
                if (childId != null && scopedIds.add(childId)) {
                    nextFrontier.add(childId);
                }
            }
            frontier = nextFrontier;
        }
        return scopedIds;
    }

    public boolean isWithinAdministeredHierarchy(Long userId, Long targetChurchId) {
        if (userId == null || targetChurchId == null) return false;
        Set<Long> managedParentIds = administeredChurchIds(userId);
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
        if (userChurchScopeRepository.existsByUserIdAndChurchId(member.getUserId(), targetChurchId)
                || hasActiveAssignmentForChurch(member.getUserId(), targetChurchId)) {
            // Explicitly scoped church: allow only if it is a sub-church target, not managed parent assignment target
            Church target = churchRepository.findById(targetChurchId).orElse(null);
            return target != null && target.getParentChurch() != null;
        }
        Church target = churchRepository.findById(targetChurchId).orElse(null);
        if (target == null || target.getParentChurch() == null) return false;
        return isWithinAdministeredHierarchy(member.getUserId(), targetChurchId);
    }

    /**
     * Active sub-church administrator assignments are authoritative scopes in their own right:
     * the assignee manages the assigned sub-church and every descendant beneath it. They are
     * unioned with explicit {@code user_church_scopes} grants, never subtracted from them.
     */
    /** True when the caller holds the church-administrator role, regardless of assignment. */
    private boolean isChurchAdministrator() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .filter(java.util.Objects::nonNull)
                .map(a -> a.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(a -> a.equals(AuthorityRoles.ROLE_CHURCH_ADMIN) || a.equals(AuthorityRoles.CHURCH_ADMIN));
    }

    private Set<Long> administeredChurchIds(Long userId) {
        Set<Long> churchIds = new HashSet<>();
        if (userId == null) return churchIds;
        userChurchScopeRepository.findByUserId(userId).forEach(scope -> {
            if (scope.getChurch() != null && scope.getChurch().getId() != null) {
                churchIds.add(scope.getChurch().getId());
            }
        });
        activeAssignments(userId).forEach(assignment -> {
            Long churchId = assignmentChurchId(assignment);
            if (churchId != null) churchIds.add(churchId);
        });
        return churchIds;
    }

    private boolean hasActiveAssignmentForChurch(Long userId, Long churchId) {
        if (userId == null || churchId == null) return false;
        return activeAssignments(userId).stream()
                .map(this::assignmentChurchId)
                .anyMatch(churchId::equals);
    }

    private List<SubChurchAdminAssignment> activeAssignments(Long userId) {
        return assignmentRepository.findByAssigneeUserIdAndStatus(userId, SubChurchAdminAssignment.Status.ACTIVE).stream()
                .filter(assignment -> assignment != null
                        && assignment.getStatus() == SubChurchAdminAssignment.Status.ACTIVE)
                .toList();
    }

    private Long assignmentChurchId(SubChurchAdminAssignment assignment) {
        if (assignment == null || assignment.getChurch() == null) return null;
        return assignment.getChurch().getId();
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

    /**
     * T120 (SC-004): resolves the caller's own church through the same immutable-first
     * identity resolution as {@link #getCurrentMemberOrNull}. The identity comes from the
     * verified authentication principal (never from client input), and the result scopes the
     * caller's own reads; it never returns another church's rows.
     */
    public Church getLoggedInUserChurch() throws ResourceNotFoundException {
        try {
            Member member = resolveMember(SecurityContextHolder.getContext().getAuthentication())
                    .orElseThrow(() -> new ResourceNotFoundException("User church not found"));
            if (member.getChurch() == null || member.getChurch().getId() == null) {
                throw new ResourceNotFoundException("User church not found");
            }
            return churchRepository.findById(member.getChurch().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("User church not found"));

        } catch (NullPointerException e) {
            throw new ResourceNotFoundException(e.getMessage());
        } catch (Exception e) {
            throw new ResourceNotFoundException(e.getMessage());
        }
    }

    /**
     * T120 (SC-004): resolves the caller's own member row through the unscoped
     * {@code findByUserId}/{@code findByIdentifier} reads. Same immutable-first self-identity
     * contract as {@link #getCurrentMemberOrNull}: the identifier is only the fallback, and
     * every downstream data read scope-checks the resolved church.
     */
    public Member getLoggedInUser() throws ResourceNotFoundException {
        try {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) throw new ResourceNotFoundException("Authentication context is missing");
            return resolveMember(auth)
                    .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (NullPointerException e) {
            throw new ResourceNotFoundException("Authentication context is missing");
        } catch (Exception e) {
            throw new ResourceNotFoundException(e.getMessage());
        }
    }
}
