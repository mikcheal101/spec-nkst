package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fail-closed proof for the defensive null-commit guard in
 * {@link MemberGuestCredentialSupport}. No secret material may appear in the
 * failure, and nothing downstream (provisioning, dispatch) may run.
 */
@ExtendWith(MockitoExtension.class)
class MemberGuestCredentialSupportTxAnomalyTest {

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private TierScopeResolver tierScopeResolver;
    @Mock private TierAuditEmitter tierAuditEmitter;
    @Mock private PhoneNumberNormalizer phoneNumberNormalizer;

    @Test
    void failsClosedWhenGuestTransactionReturnsNull() {
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");
        when(tierScopeResolver.currentActor(7L)).thenReturn(actor);
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(7L);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);

        try (MockedConstruction<TransactionTemplate> templates = mockConstruction(
                TransactionTemplate.class, (tx, ctx) -> when(tx.execute(any())).thenReturn(null))) {
            MemberGuestCredentialSupport support = new MemberGuestCredentialSupport(
                    memberRepository, churchRepository, memberEventOutbox,
                    credentialProvisioningClient, transactionManager, tierScopeResolver,
                    tierAuditEmitter, new MemberSearchOutboxSupport(memberEventOutbox, () -> null),
                    phoneNumberNormalizer);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> support.createGuest(7L, "08030000000", "Ada", "Obi"));

            assertEquals("Guest transaction did not commit", thrown.getMessage());
            assertFalse(thrown.getMessage().contains("08030000000"),
                    "contact material leaked into failure message");
            assertNotNull(templates);
        }
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
        verify(memberEventOutbox, never()).dispatch(anyLong());
        verify(memberEventOutbox, never()).cancel(anyLong(), anyString());
    }
}
