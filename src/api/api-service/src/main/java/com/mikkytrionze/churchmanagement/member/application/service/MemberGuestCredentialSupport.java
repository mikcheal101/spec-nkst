package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import com.mikkytrionze.role.application.dto.ERole;

import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Guest creation; commit-then-provision ordering preserved. */
@Slf4j
public class MemberGuestCredentialSupport {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final MemberEventOutbox memberEventOutbox;
    private final CredentialProvisioningClient credentialProvisioningClient;
    private final PlatformTransactionManager transactionManager;
    private final TierScopeResolver tierScopeResolver;
    private final TierAuditEmitter tierAuditEmitter;
    private final MemberSearchOutboxSupport outboxSupport;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    public MemberGuestCredentialSupport(MemberRepository memberRepository,
            ChurchRepository churchRepository, MemberEventOutbox memberEventOutbox,
            CredentialProvisioningClient credentialProvisioningClient,
            PlatformTransactionManager transactionManager, TierScopeResolver tierScopeResolver,
            TierAuditEmitter tierAuditEmitter, MemberSearchOutboxSupport outboxSupport,
            PhoneNumberNormalizer phoneNumberNormalizer) {
        this.memberRepository = memberRepository;
        this.churchRepository = churchRepository;
        this.memberEventOutbox = memberEventOutbox;
        this.credentialProvisioningClient = credentialProvisioningClient;
        this.transactionManager = transactionManager;
        this.tierScopeResolver = tierScopeResolver;
        this.tierAuditEmitter = tierAuditEmitter;
        this.outboxSupport = outboxSupport;
        this.phoneNumberNormalizer = phoneNumberNormalizer;
    }

    public MemberCreateResponse createGuest(Long churchId, String tel,
            String firstName, String lastName) {
        TierScopeResolver.Actor actor = tierScopeResolver.currentActor(churchId);
        try {
            return createGuestInner(churchId, tel, firstName, lastName, actor);
        } catch (TierDenialProblem denial) {
            tierAuditEmitter.recordBlocked(actor, churchId, null, "GUEST_CREATE_DENIED");
            throw denial;
        }
    }

    private MemberCreateResponse createGuestInner(Long churchId, String tel,
            String firstName, String lastName, TierScopeResolver.Actor actor) {
        tierScopeResolver.requireTierActor(churchId);
        Church church = loadActiveChurch(churchId);
        String canonicalTel = requireUsableTel(tel);
        CommittedGuest committed = commitGuest(church, canonicalTel, firstName, lastName, actor);
        return provisionGuest(committed, canonicalTel);
    }

    private Church loadActiveChurch(Long churchId) {
        Church church = churchRepository.findById(churchId)
                .orElseThrow(TierDenialProblem::new);
        if (!"ACTIVE".equalsIgnoreCase(church.getStatus())) {
            throw new TierDenialProblem();
        }
        return church;
    }

    private String requireUsableTel(String tel) {
        Map<String, String> contactErrors = MemberContactValidator.validateForCreate(tel, null);
        if (!contactErrors.isEmpty()) {
            throw new MemberContactValidator.ValidationException(contactErrors);
        }
        final String canonicalTel;
        try {
            canonicalTel = phoneNumberNormalizer.normalize(tel);
        } catch (IllegalArgumentException invalid) {
            throw new MemberContactValidator.ValidationException(
                    Map.of("tel", "MEMBER_PHONE_INVALID"));
        }
        if (memberRepository.existsByTel(canonicalTel)) {
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this phone number already exists");
        }
        return canonicalTel;
    }

    private CommittedGuest commitGuest(Church church, String tel,
            String firstName, String lastName, TierScopeResolver.Actor actor) {
        Member guest = buildGuest(church, tel, firstName, lastName);
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        CommittedGuest committed;
        try {
            committed = template.execute(status -> commitGuestInTransaction(
                    guest, church, actor));
        } catch (DataIntegrityViolationException duplicate) {
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this phone number already exists");
        }
        if (committed == null) {
            throw new IllegalStateException("Guest transaction did not commit");
        }
        return committed;
    }

    private CommittedGuest commitGuestInTransaction(Member guest, Church church,
            TierScopeResolver.Actor actor) {
        Member persisted = memberRepository.saveAndFlush(guest);
        MemberTierAuditPayload audit = tierAuditEmitter.recordSuccess(
                "GUEST_CREATED", actor, church.getId(), persisted.getId(), "NONE", "GUEST");
        MemberResponse mapped = MemberMapper.toResponse(persisted);
        MemberEventOutbox.Enqueued outbox = memberEventOutbox.enqueueMemberCreated(
                persisted.getId(), persisted.getTel(), List.of(ERole.MEMBER_UNBAPTISED.name()));
        return new CommittedGuest(persisted.getId(), mapped, audit, outbox);
    }

    private MemberCreateResponse provisionGuest(CommittedGuest committed, String tel) {
        CredentialProvisioningClient.ProvisionResult result = credentialProvisioningClient
                .provision(committed.memberId(), tel,
                        List.of(ERole.MEMBER_UNBAPTISED.name()));
        if ("ACCOUNT_LINK_REQUIRES_VERIFICATION".equals(result.errorCode())) {
            memberEventOutbox.cancel(committed.outbox().id(),
                    "ACCOUNT_LINK_REQUIRES_VERIFICATION");
            throw new ConflictException("ACCOUNT_LINK_REQUIRES_VERIFICATION",
                    "An account already exists for this contact and requires ownership verification");
        }
        outboxSupport.dispatchAfterCommit(committed.outbox().id());
        log.info("Created guest with id: {}", committed.memberId());
        return toGuestResponse(committed, result);
    }

    private Member buildGuest(Church church, String tel, String firstName, String lastName) {
        return Member.builder()
                .tel(tel)
                .firstName(firstName)
                .lastName(lastName)
                .gender(Gender.MALE)
                .isBaptised(false)
                .church(church)
                .tier(MemberTier.GUEST)
                .tierVersion(0L)
                .suspended(false)
                .revoked(false)
                .build();
    }

    private MemberCreateResponse toGuestResponse(CommittedGuest committed,
            CredentialProvisioningClient.ProvisionResult result) {
        MemberCreateResponse response = MemberCreateResponse.from(committed.response());
        response.setTier(MemberTier.GUEST.name());
        response.setTierVersion(0L);
        response.setCredentialStatus(result.credentialStatus());
        if ("ISSUED".equals(result.credentialStatus()) && result.temporaryPassword() != null) {
            response.setCredential(new OneTimeCredential(result.username(),
                    result.temporaryPassword(), result.expiresAt()));
        } else if ("FAILED".equals(result.credentialStatus())) {
            response.setCredentialError(new MemberCreateResponse.CredentialError(
                    result.errorCode(), "Credential issuance failed; retry is available"));
        }
        return response;
    }

    private record CommittedGuest(Long memberId, MemberResponse response,
            MemberTierAuditPayload audit, MemberEventOutbox.Enqueued outbox) {
    }
}
