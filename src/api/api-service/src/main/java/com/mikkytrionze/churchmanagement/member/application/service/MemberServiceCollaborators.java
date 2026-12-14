package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Wiring-only bundle of the facade's supports; carries no behavior itself. */
final class MemberServiceCollaborators {

    final MemberCanonicalContactSupport contacts;
    final MemberSearchOutboxSupport outbox;
    final MemberScopeGuardSupport guard;
    final MemberCreateSupport create;
    final MemberGuestCredentialSupport guest;
    final MemberCredentialRetrySupport retry;
    final MemberQuerySupport query;
    final MemberDirectorySupport directory;
    final MemberUpdateSupport update;

    MemberServiceCollaborators(MemberRepository memberRepository,
            BaptismRecordService baptismRecordService, ChurchRepository churchRepository,
            SecurityUtils securityUtils, MemberEventOutbox memberEventOutbox,
            CredentialProvisioningClient credentialProvisioningClient,
            PhoneNumberNormalizer phoneNumberNormalizer,
            PlatformTransactionManager transactionManager, JdbcTemplate jdbcTemplate,
            SecurityDenialAuditService denialAuditService,
            IdentityDirectoryClient identityDirectoryClient,
            UserChurchScopeRepository userChurchScopeRepository,
            SubChurchAdminAssignmentRepository assignmentRepository,
            com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository,
            com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository,
            TierScopeResolver tierScopeResolver, TierAuditEmitter tierAuditEmitter,
            java.util.function.Supplier<com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService> searchOutbox) {
        this.contacts = new MemberCanonicalContactSupport(phoneNumberNormalizer, jdbcTemplate);
        this.outbox = new MemberSearchOutboxSupport(memberEventOutbox, searchOutbox);
        this.guard = new MemberScopeGuardSupport(securityUtils, denialAuditService,
                userChurchScopeRepository, assignmentRepository);
        this.create = new MemberCreateSupport(memberRepository, baptismRecordService,
                churchRepository, securityUtils, memberEventOutbox, credentialProvisioningClient,
                transactionManager, contacts, outbox);
        this.guest = new MemberGuestCredentialSupport(memberRepository, churchRepository,
                memberEventOutbox, credentialProvisioningClient, transactionManager,
                tierScopeResolver, tierAuditEmitter, outbox, phoneNumberNormalizer);
        this.retry = new MemberCredentialRetrySupport(memberRepository, securityUtils,
                credentialProvisioningClient, contacts);
        this.query = new MemberQuerySupport(memberRepository, securityUtils, guard);
        this.directory = new MemberDirectorySupport(memberRepository, churchRepository,
                securityUtils, identityDirectoryClient, guard);
        this.update = new MemberUpdateSupport(memberRepository, baptismRecordService,
                churchRepository, securityUtils, memberEventOutbox, deaconRepository,
                elderRepository, guard, outbox);
    }
}
