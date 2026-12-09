package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.DirectoryChurch;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberDirectoryMapper;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;

import java.util.List;

/** Read-only directory projections, gated by the caller's scope. */
public class MemberDirectorySupport {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final IdentityDirectoryClient identityDirectoryClient;
    private final MemberScopeGuardSupport scopeGuard;

    public MemberDirectorySupport(MemberRepository memberRepository,
            ChurchRepository churchRepository, SecurityUtils securityUtils,
            IdentityDirectoryClient identityDirectoryClient,
            MemberScopeGuardSupport scopeGuard) {
        this.memberRepository = memberRepository;
        this.churchRepository = churchRepository;
        this.securityUtils = securityUtils;
        this.identityDirectoryClient = identityDirectoryClient;
        this.scopeGuard = scopeGuard;
    }

    MemberDirectoryResponse getDirectory(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findWithChurchById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", id));
        if (member.getChurch() == null
                || !scopeGuard.isChurchVisible(member.getChurch().getId())) {
            scopeGuard.denyOutsideScope(id, "MEMBER_READ");
        }
        return MemberDirectoryMapper.toResponse(member);
    }

    AccountDirectoryResponse getDirectoryByUser(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Long authorizedChurchId = authorizedChurchId(userId);
        if (authorizedChurchId == null && !securityUtils.isSuperAdmin()) {
            scopeGuard.denyOutsideScope(userId, "MEMBER_READ");
        }
        DirectoryChurch directoryChurch = loadDirectoryChurch(authorizedChurchId, userId);
        IdentityDirectoryClient.DirectoryIdentity identity = identityDirectoryClient
                .find(userId).orElseThrow(() -> new ResourceNotFoundException("Member", userId));
        return AccountDirectoryResponse.builder()
                .userId(identity.userId())
                .username(identity.username())
                .fullName(identity.fullName())
                .email(identity.email())
                .phoneNumber(identity.phoneNumber())
                .church(directoryChurch)
                .readOnly(true)
                .build();
    }

    private Long authorizedChurchId(Long userId) {
        List<Long> affiliationIds = scopeGuard.affiliationChurchIds(userId);
        return affiliationIds.stream()
                .filter(scopeGuard::isChurchVisible)
                .findFirst()
                .orElse(null);
    }

    private DirectoryChurch loadDirectoryChurch(Long churchId, Long userId) {
        if (churchId == null) {
            return null;
        }
        Church church = churchRepository.findById(churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", userId));
        return DirectoryChurch.builder()
                .id(church.getId())
                .name(church.getName())
                .address(church.getAddress())
                .build();
    }
}
