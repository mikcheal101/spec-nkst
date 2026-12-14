package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import jakarta.transaction.Transactional;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

/** Facade over focused member supports; signatures, wiring, and tx boundaries unchanged. */
@Slf4j
@Service
public class MemberServiceImpl implements MemberService {

    private final SelfTargetGuard selfTargetGuard;
    private final MemberServiceCollaborators supports;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    public MemberServiceImpl(MemberRepository memberRepository,
            BaptismRecordService baptismRecordService, ChurchRepository churchRepository,
            SecurityUtils securityUtils, MemberEventOutbox memberEventOutbox,
            CredentialProvisioningClient credentialProvisioningClient,
            PhoneNumberNormalizer phoneNumberNormalizer,
            PlatformTransactionManager transactionManager, JdbcTemplate jdbcTemplate,
            SelfTargetGuard selfTargetGuard, SecurityDenialAuditService denialAuditService,
            IdentityDirectoryClient identityDirectoryClient,
            UserChurchScopeRepository userChurchScopeRepository,
            SubChurchAdminAssignmentRepository assignmentRepository,
            com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository,
            com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository,
            TierScopeResolver tierScopeResolver,
            com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter tierAuditEmitter) {
        this.selfTargetGuard = selfTargetGuard;
        this.supports = new MemberServiceCollaborators(memberRepository, baptismRecordService,
                churchRepository, securityUtils, memberEventOutbox, credentialProvisioningClient,
                phoneNumberNormalizer, transactionManager, jdbcTemplate, denialAuditService,
                identityDirectoryClient, userChurchScopeRepository, assignmentRepository,
                deaconRepository, elderRepository, tierScopeResolver, tierAuditEmitter,
                () -> searchOutboxService);
    }

    @Override
    public MemberResponse getById(Long id) {
        log.info("Getting Member by Id: {}", id);
        Member member = supports.query.loadMember(id, null);
        supports.guard.assertMemberReadable(member, "MEMBER_READ");
        return MemberMapper.toResponse(member);
    }

    @Override
    public Member findMemberById(Long id) {
        log.info("Finding Member by Id: {}", id);
        return supports.query.loadMember(id, null);
    }

    @Override
    @Transactional
    public void deleteMember(Long id) {
        log.info("Deleting Member with id: {}", id);
        // Self-target is decided before any scope lookup or mutation.
        selfTargetGuard.assertNotSelfMember(id);
        Member member = supports.query.loadMember(id, null);
        MemberEventOutbox.Enqueued deleted = supports.update.softDelete(member);
        supports.outbox.dispatchAfterCommit(deleted.id());
    }

    @Override
    public MemberCreateResponse saveMember(MemberRequest memberRequest) {
        if (memberRequest != null) {
            // Service-level phone backstop: non-controller callers get the same
            // 422 field-error failure the controller advice renders for this type.
            Map<String, String> contactErrors = MemberContactValidator.validateForCreate(
                    memberRequest.getTel(), memberRequest.getEmailAddress());
            if (!contactErrors.isEmpty()) {
                throw new MemberContactValidator.ValidationException(contactErrors);
            }
            memberRequest.setEmailAddress(
                    MemberContactValidator.normalizeEmailToNull(memberRequest.getEmailAddress()));
        }
        return supports.create.saveMember(memberRequest);
    }

    @Override
    public MemberCreateResponse createGuest(Long churchId, String tel, String firstName,
            String lastName) {
        return supports.guest.createGuest(churchId, tel, firstName, lastName);
    }

    @Override
    public CredentialStatusResponse retryCredential(Long memberId) {
        return supports.retry.retryCredential(memberId);
    }

    /** Attributes an admin-create unique violation to the exact conflicting contact. */
    static ConflictException attributeCreateConflict(DataIntegrityViolationException duplicate,
            String canonicalTel, String canonicalEmail) {
        return MemberCanonicalContactSupport.attributeCreateConflict(duplicate, canonicalTel,
                canonicalEmail);
    }

    /** Reads the fired constraint name from the database error text. */
    static String createConflictHint(DataIntegrityViolationException duplicate) {
        return MemberCanonicalContactSupport.createConflictHint(duplicate);
    }

    @Override
    @Transactional
    public MemberResponse updateMember(Long id, UpdateMemberRequest memberRequest) {
        // Self-target is decided before the record load, scope, or any field change.
        selfTargetGuard.assertNotSelfMember(id);
        Member savedMember = supports.query.loadMember(id, null);
        return supports.update.updateMember(savedMember, memberRequest);
    }

    @Override
    public Page<MemberResponse> getAllMembers(Pageable pageable) {
        return getAllMembers(pageable, null);
    }

    @Override
    public Page<MemberResponse> getAllMembers(Pageable pageable, Boolean baptised) {
        return supports.query.getAllMembers(pageable, baptised);
    }

    @Override
    public Page<MemberResponse> getAllChurchMembers(Long churchId, Pageable pageable) {
        return getAllChurchMembers(churchId, pageable, null);
    }

    @Override
    public Page<MemberResponse> getAllChurchMembers(Long churchId, Pageable pageable,
            Boolean baptised) {
        return supports.query.getAllChurchMembers(churchId, pageable, baptised);
    }

    @Override
    @Deprecated(forRemoval = false)
    public MemberResponse getChurchMember(Long churchId, Long memberId) {
        return supports.query.getChurchMember(churchId, memberId);
    }

    @Override
    public Page<MemberResponse> fetchProspectiveAdmins(Long churchId, Pageable pageable) {
        return supports.query.fetchProspectiveAdmins(churchId, pageable);
    }

    @Override
    public void processUserUpdatedEvent(UserUpdatedEvent userUpdatedEvent) {
        supports.update.processUserUpdatedEvent(userUpdatedEvent);
    }

    @Override
    public Page<MemberResponse> searchMembers(String query, Pageable pageable) {
        return searchMembers(query, pageable, null);
    }

    @Override
    public Page<MemberResponse> searchMembers(String query, Pageable pageable,
            Boolean baptised) {
        return supports.query.searchMembers(query, pageable, baptised);
    }

    @Override
    public MemberDirectoryResponse getDirectory(Long id) {
        return supports.directory.getDirectory(id);
    }

    @Override
    public AccountDirectoryResponse getDirectoryByUser(Long userId) {
        return supports.directory.getDirectoryByUser(userId);
    }
}
