package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.role.application.dto.ERole;

import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Admin-create provisioning: commit-then-provision with exact conflict attribution. */
@Slf4j
public class MemberCreateSupport {

    private final MemberRepository memberRepository;
    private final BaptismRecordService baptismRecordService;
    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final MemberEventOutbox memberEventOutbox;
    private final CredentialProvisioningClient credentialProvisioningClient;
    private final PlatformTransactionManager transactionManager;
    private final MemberCanonicalContactSupport contacts;
    private final MemberSearchOutboxSupport outboxSupport;

    public MemberCreateSupport(MemberRepository memberRepository,
            BaptismRecordService baptismRecordService, ChurchRepository churchRepository,
            SecurityUtils securityUtils, MemberEventOutbox memberEventOutbox,
            CredentialProvisioningClient credentialProvisioningClient,
            PlatformTransactionManager transactionManager,
            MemberCanonicalContactSupport contacts, MemberSearchOutboxSupport outboxSupport) {
        this.memberRepository = memberRepository;
        this.baptismRecordService = baptismRecordService;
        this.churchRepository = churchRepository;
        this.securityUtils = securityUtils;
        this.memberEventOutbox = memberEventOutbox;
        this.credentialProvisioningClient = credentialProvisioningClient;
        this.transactionManager = transactionManager;
        this.contacts = contacts;
        this.outboxSupport = outboxSupport;
    }

    public MemberCreateResponse saveMember(MemberRequest memberRequest) {
        Church church = resolveChurch(memberRequest);
        String tel = contacts.canonicalPhone(memberRequest.getTel());
        String email = MemberCanonicalContactSupport.canonicalEmail(
                memberRequest.getEmailAddress());
        String username = resolveUsername(tel, email);
        precheckContacts(tel, email);
        Member member = buildMember(memberRequest, church, tel, email);
        List<String> roles = List.of(Boolean.TRUE.equals(memberRequest.getIsBaptised())
                ? ERole.MEMBER_BAPTISED.name() : ERole.MEMBER_UNBAPTISED.name());
        CommittedMember committed = commitMember(memberRequest, member, username, roles);
        return provisionAndRespond(committed, username, roles);
    }

    private Church resolveChurch(MemberRequest memberRequest) {
        if (memberRequest == null || memberRequest.getChurchId() == null) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "MEMBER_CHURCH_REQUIRED");
        }
        securityUtils.assertChurchScope(memberRequest.getChurchId());
        Church church = churchRepository.findById(memberRequest.getChurchId())
                .orElseThrow(() -> new ResourceNotFoundException("Church",
                        memberRequest.getChurchId()));
        if (!"ACTIVE".equalsIgnoreCase(church.getStatus())) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "MEMBER_CHURCH_INACTIVE");
        }
        BaptismStateRules.assertValidState(memberRequest.getIsBaptised(), memberRequest);
        return church;
    }

    private String resolveUsername(String tel, String email) {
        String username = !tel.isBlank() ? tel : email;
        if (username.isBlank()) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "VALIDATION_ERROR");
        }
        return username;
    }

    private void precheckContacts(String tel, String email) {
        if (!tel.isBlank() && (memberRepository.existsByTel(tel)
                || contacts.canonicalTakenByAnyone("canonical_tel", tel))) {
            throw new ConflictException("MEMBER_PHONE_CONFLICT",
                    "A member with this canonical phone number already exists");
        }
        if (!email.isBlank() && contacts.canonicalTakenByAnyone("canonical_email", email)) {
            throw new ConflictException("MEMBER_EMAIL_CONFLICT",
                    "A member with this canonical email address already exists");
        }
    }

    private Member buildMember(MemberRequest req, Church church, String tel, String email) {
        return Member.builder()
                .tel(tel)
                .firstName(req.getFirstName())
                .middleName(req.getMiddleName())
                .lastName(req.getLastName())
                .emailAddress(email.isBlank() ? null : email)
                .gender(Gender.valueOf(req.getGender().toUpperCase()))
                .isBaptised(req.getIsBaptised())
                .address(req.getAddress())
                .church(church)
                .build();
    }

    private CommittedMember commitMember(MemberRequest req, Member member,
            String username, List<String> roles) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        CommittedMember committed;
        try {
            committed = template.execute(status -> commitInTransaction(req, member,
                    username, roles));
        } catch (DataIntegrityViolationException duplicate) {
            throw MemberCanonicalContactSupport.attributeCreateConflict(duplicate,
                    contacts.canonicalPhone(req.getTel()),
                    MemberCanonicalContactSupport.canonicalEmail(req.getEmailAddress()));
        }
        if (committed == null) {
            throw new IllegalStateException("Member transaction did not commit");
        }
        return committed;
    }

    private CommittedMember commitInTransaction(MemberRequest req, Member member,
            String username, List<String> roles) {
        if (Boolean.TRUE.equals(req.getIsBaptised())) {
            BaptismRecord baptismRecord = BaptismRecord.builder()
                    .dateOfBaptism(req.getDateOfBaptism())
                    .bibleVerse(req.getBibleVerse())
                    .serialNumber(req.getSerialNumber())
                    .baptizedBy(req.getBaptisedBy())
                    .worshipCenter(req.getWorshipCenter())
                    .remark(req.getRemark())
                    .build();
            member.setBaptismRecord(baptismRecordService.save(baptismRecord));
        }
        Member persisted = memberRepository.saveAndFlush(member);
        MemberResponse mapped = MemberMapper.toResponse(persisted);
        outboxSupport.enqueueUpsert(persisted);
        MemberEventOutbox.Enqueued outbox = memberEventOutbox.enqueueMemberCreated(
                persisted.getId(), username, roles);
        return new CommittedMember(persisted, mapped, outbox);
    }

    private MemberCreateResponse provisionAndRespond(CommittedMember committed,
            String username, List<String> roles) {
        CredentialProvisioningClient.ProvisionResult result = credentialProvisioningClient
                .provision(committed.member().getId(), username, roles);
        if ("ACCOUNT_LINK_REQUIRES_VERIFICATION".equals(result.errorCode())) {
            memberEventOutbox.cancel(committed.outbox().id(),
                    "ACCOUNT_LINK_REQUIRES_VERIFICATION");
            throw new ConflictException("ACCOUNT_LINK_REQUIRES_VERIFICATION",
                    "An account already exists for this phone/email and requires ownership verification");
        }
        outboxSupport.dispatchAfterCommit(committed.outbox().id());
        MemberCreateResponse response = MemberCreateResponse.from(committed.response());
        attachCredential(response, result);
        log.info("Saved Member with id: {}", committed.member().getId());
        return response;
    }

    private void attachCredential(MemberCreateResponse response,
            CredentialProvisioningClient.ProvisionResult result) {
        response.setCredentialStatus(result.credentialStatus());
        if ("ISSUED".equals(result.credentialStatus()) && result.temporaryPassword() != null) {
            response.setCredential(new OneTimeCredential(result.username(),
                    result.temporaryPassword(), result.expiresAt()));
        } else if ("FAILED".equals(result.credentialStatus())) {
            response.setCredentialError(new MemberCreateResponse.CredentialError(
                    result.errorCode(), "Credential issuance failed; retry is available"));
        }
    }

    private record CommittedMember(Member member, MemberResponse response,
            MemberEventOutbox.Enqueued outbox) {
    }
}
