package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.role.application.dto.ERole;

import java.util.List;

/** Credential retry: remote provisioning never pins a database transaction. */
public class MemberCredentialRetrySupport {

    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final CredentialProvisioningClient credentialProvisioningClient;
    private final MemberCanonicalContactSupport contacts;

    public MemberCredentialRetrySupport(MemberRepository memberRepository,
            SecurityUtils securityUtils,
            CredentialProvisioningClient credentialProvisioningClient,
            MemberCanonicalContactSupport contacts) {
        this.memberRepository = memberRepository;
        this.securityUtils = securityUtils;
        this.credentialProvisioningClient = credentialProvisioningClient;
        this.contacts = contacts;
    }

    public CredentialStatusResponse retryCredential(Long memberId) {
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findWithChurchById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", memberId));
        securityUtils.assertChurchScope(member.getChurch().getId());
        String username = usernameFor(member);
        List<String> roles = List.of(member.isBaptised()
                ? ERole.MEMBER_BAPTISED.name() : ERole.MEMBER_UNBAPTISED.name());
        CredentialProvisioningClient.ProvisionResult result =
                credentialProvisioningClient.provision(memberId, username, roles);
        if ("ISSUED".equals(result.credentialStatus())) {
            credentialProvisioningClient.relink(memberId, username);
        }
        return new CredentialStatusResponse(memberId, member.getUserId(),
                result.credentialStatus());
    }

    private String usernameFor(Member member) {
        String username = contacts.canonicalPhone(member.getTel());
        if (username.isBlank()) {
            username = member.getEmailAddress() == null ? ""
                    : member.getEmailAddress().trim().toLowerCase();
        }
        return username;
    }
}
