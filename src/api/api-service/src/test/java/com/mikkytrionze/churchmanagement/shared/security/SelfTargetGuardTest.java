package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SelfTargetGuardTest {

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private SecurityDenialAuditService denialAuditService;

    @InjectMocks
    private SelfTargetGuard guard;

    @Test
    void deniesSelfMemberIdAndWritesOneDenial() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThatThrownBy(() -> guard.assertNotSelfMember(5L))
                .isInstanceOf(SelfTargetNotAllowedException.class)
                .hasMessageContaining("this operation");
        verify(denialAuditService).recordDenied(SelfTargetGuard.ACTION_SELF_TARGET, "MEMBER", "5",
                SelfTargetNotAllowedException.CODE);
    }

    @Test
    void allowsAnotherMemberId() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThatCode(() -> guard.assertNotSelfMember(6L)).doesNotThrowAnyException();
        verify(denialAuditService, never()).recordDenied(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void deniesWhenActorIdentityIsUnresolved() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThatThrownBy(() -> guard.assertNotSelfMember(6L))
                .isInstanceOf(SelfTargetNotAllowedException.class);
        verify(denialAuditService).recordDenied(SelfTargetGuard.ACTION_SELF_TARGET, "MEMBER", "6",
                SelfTargetNotAllowedException.CODE);
    }

    @Test
    void deniesSelfUserId() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);

        assertThatThrownBy(() -> guard.assertNotSelfMemberUser(100L))
                .isInstanceOf(SelfTargetNotAllowedException.class);
    }

    @Test
    void allowsAnotherUserId() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);

        assertThatCode(() -> guard.assertNotSelfMemberUser(101L)).doesNotThrowAnyException();
    }

    @Test
    void roleCheckOnlyAppliesToDeaconAndElder() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);

        assertThatThrownBy(() -> guard.assertNotSelfRoleChange(100L, "DEACON"))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);
        assertThatThrownBy(() -> guard.assertNotSelfRoleChange(100L, "ELDER"))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, "CHURCH_ADMIN"))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, "PASTOR"))
                .doesNotThrowAnyException();
    }

    @Test
    void deniesUnresolvedActorForSelfRoleChange() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);

        assertThatThrownBy(() -> guard.assertNotSelfRoleChange(101L, "DEACON"))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);
    }

    @Test
    void superAdminIsExemptFromSelfGuards() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        assertThatCode(() -> guard.assertNotSelfMember(5L)).doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfMemberUser(100L)).doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, "DEACON"))
                .doesNotThrowAnyException();
    }


    @Test
    void deniesWhenTheActorRowHasNoId() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().build());

        assertThatThrownBy(() -> guard.assertNotSelfMember(6L))
                .isInstanceOf(SelfTargetNotAllowedException.class);
    }

    @Test
    void aNullMemberIdIsNotASelfTarget() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThatCode(() -> guard.assertNotSelfMember(null)).doesNotThrowAnyException();
    }

    @Test
    void aNullTargetUserIdIsNotASelfTargetForRoleChanges() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThatCode(() -> guard.assertNotSelfMemberUser(null)).doesNotThrowAnyException();
        // An accountless member is eligible: its missing user id is not "self".
        assertThatCode(() -> guard.assertNotSelfRoleChange(null, 6L, "deacon"))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfRoleChange(null, "deacon"))
                .doesNotThrowAnyException();
    }

    @Test
    void selfIsDeniedByMemberIdWhenTheTargetHasNoLinkedUser() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThatThrownBy(() -> guard.assertNotSelfRoleChange(null, 5L, "ELDER"))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);
    }

    @Test
    void anUnknownOrNullRoleNameIsIgnored() {
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, null)).doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, "  ")).doesNotThrowAnyException();
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, "TREASURER")).doesNotThrowAnyException();
    }

    @Test
    void roleNamesAreTrimmedAndCaseInsensitive() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);

        assertThatThrownBy(() -> guard.assertNotSelfRoleChange(100L, "  elder  "))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);
    }

    @Test
    void superAdminExemptionWinsEvenForANullRoleName() {
        assertThatCode(() -> guard.assertNotSelfRoleChange(100L, null)).doesNotThrowAnyException();
    }
}
