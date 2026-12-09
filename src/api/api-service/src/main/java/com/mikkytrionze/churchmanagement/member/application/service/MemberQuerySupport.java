package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;

import java.util.List;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/** Paged lists, scoped search, and prospective-admin reads. */
@Slf4j
public class MemberQuerySupport {

    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final MemberScopeGuardSupport scopeGuard;

    public MemberQuerySupport(MemberRepository memberRepository, SecurityUtils securityUtils,
            MemberScopeGuardSupport scopeGuard) {
        this.memberRepository = memberRepository;
        this.securityUtils = securityUtils;
        this.scopeGuard = scopeGuard;
    }

    Member loadMember(Long id, Long churchId) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", id));
        if (churchId != null && churchId > 0 && !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Member", id);
        }
        return member;
    }

    Page<MemberResponse> getAllMembers(Pageable pageable, Boolean baptised) {
        log.info("Fetching members based on: {}, baptised: {}", pageable, baptised);
        Page<Member> members;
        if (securityUtils.isSuperAdmin()) {
            members = baptised == null
                    ? memberRepository.findAll(pageable)
                    : memberRepository.findAllByIsBaptised(baptised, pageable);
        } else {
            members = scopedMembers(pageable, baptised);
        }
        return members.map(MemberMapper::toResponse);
    }

    private Page<Member> scopedMembers(Pageable pageable, Boolean baptised) {
        Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
        if (scopedChurchIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, 0);
        }
        Long excludeMemberId = scopeGuard.managementSelfMemberId();
        return baptised == null
                ? memberRepository.findAllByChurchIdInExcluding(scopedChurchIds,
                        excludeMemberId, pageable)
                : memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(scopedChurchIds,
                        baptised, excludeMemberId, pageable);
    }

    Page<MemberResponse> getAllChurchMembers(Long churchId, Pageable pageable,
            Boolean baptised) {
        log.info("Fetching members of church {} with page: {}, baptised: {}",
                churchId, pageable, baptised);
        if (!scopeGuard.isChurchVisible(churchId)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Church scope denied");
        }
        Long excludeMemberId = scopeGuard.managementSelfMemberId();
        Page<Member> churchMembers = baptised == null
                ? memberRepository.findAllByChurchIdExcluding(churchId, excludeMemberId,
                        pageable)
                : memberRepository.findAllByChurchIdAndIsBaptisedExcluding(churchId, baptised,
                        excludeMemberId, pageable);
        return churchMembers.map(MemberMapper::toResponse);
    }

    MemberResponse getChurchMember(Long churchId, Long memberId) {
        log.info("Getting deprecated church member with id: {} from church with id: {}",
                memberId, churchId);
        if (!scopeGuard.isChurchVisible(churchId)) {
            throw new ResourceNotFoundException("Member", memberId);
        }
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("Id is required!");
        }
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", memberId));
        if (member.getChurch() == null || !churchId.equals(member.getChurch().getId())) {
            throw new ResourceNotFoundException("Member", memberId);
        }
        return MemberMapper.toResponse(member);
    }

    Page<MemberResponse> fetchProspectiveAdmins(Long churchId, Pageable pageable) {
        log.info("Fetching prospective admins for church id: {}", churchId);
        securityUtils.assertChurchScope(churchId);
        Page<Member> churchAdmins = this.memberRepository
                .findAllByChurchIdAndUserTypeChurchAdmin(churchId, pageable);
        return churchAdmins.map(MemberMapper::toResponse);
    }

    Page<MemberResponse> searchMembers(String query, Pageable pageable, Boolean baptised) {
        String effectiveQuery = query == null ? "" : query.trim();
        if (securityUtils.isSuperAdmin()) {
            return baptised == null
                    ? memberRepository.searchAll(effectiveQuery, pageable)
                            .map(MemberMapper::toResponse)
                    : memberRepository.searchAllByIsBaptised(effectiveQuery, baptised, pageable)
                            .map(MemberMapper::toResponse);
        }
        Set<Long> scopedChurchIds = securityUtils.getScopedChurchIds();
        if (scopedChurchIds.isEmpty()) {
            return new PageImpl<Member>(List.of(), pageable, 0).map(MemberMapper::toResponse);
        }
        Long excludeMemberId = scopeGuard.managementSelfMemberId();
        return baptised == null
                ? memberRepository.searchByChurchIdInExcluding(scopedChurchIds, effectiveQuery,
                        excludeMemberId, pageable).map(MemberMapper::toResponse)
                : memberRepository.searchByChurchIdInAndIsBaptisedExcluding(scopedChurchIds,
                        effectiveQuery, baptised, excludeMemberId, pageable)
                        .map(MemberMapper::toResponse);
    }
}
