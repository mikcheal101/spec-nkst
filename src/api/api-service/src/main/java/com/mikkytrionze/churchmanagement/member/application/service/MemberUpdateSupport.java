package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.application.mapper.MemberMapper;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;

/** Mutation flows: update, soft-delete, and auth-link reconciliation. */
@Slf4j
public class MemberUpdateSupport {

    private final MemberRepository memberRepository;
    private final BaptismRecordService baptismRecordService;
    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final MemberEventOutbox memberEventOutbox;
    private final com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    private final com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    private final MemberScopeGuardSupport scopeGuard;
    private final MemberSearchOutboxSupport outboxSupport;

    public MemberUpdateSupport(MemberRepository memberRepository,
            BaptismRecordService baptismRecordService, ChurchRepository churchRepository,
            SecurityUtils securityUtils, MemberEventOutbox memberEventOutbox,
            com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository,
            com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository,
            MemberScopeGuardSupport scopeGuard, MemberSearchOutboxSupport outboxSupport) {
        this.memberRepository = memberRepository;
        this.baptismRecordService = baptismRecordService;
        this.churchRepository = churchRepository;
        this.securityUtils = securityUtils;
        this.memberEventOutbox = memberEventOutbox;
        this.deaconRepository = deaconRepository;
        this.elderRepository = elderRepository;
        this.scopeGuard = scopeGuard;
        this.outboxSupport = outboxSupport;
    }

    MemberResponse updateMember(Member savedMember, UpdateMemberRequest memberRequest) {
        backfillBaptismKeys(savedMember, memberRequest);
        BaptismStateRules.assertValidState(memberRequest.getIsBaptised(), memberRequest);
        scopeGuard.assertMemberWritable(savedMember, "MEMBER_UPDATE");
        if (memberRequest.getChurchId() != null) {
            securityUtils.assertChurchScope(memberRequest.getChurchId());
        }
        applyScalarFields(savedMember, memberRequest);
        changeChurch(savedMember, memberRequest);
        persistBaptism(savedMember, memberRequest);
        Member updatedMember = memberRepository.save(savedMember);
        outboxSupport.enqueueUpsert(updatedMember);
        return MemberMapper.toResponse(updatedMember);
    }

    private void applyScalarFields(Member savedMember, UpdateMemberRequest req) {
        savedMember.setBaptised(BaptismStateRules.isBaptised(req.getIsBaptised()));
        savedMember.setGender(Gender.valueOf(req.getGender()));
        savedMember.setFirstName(req.getFirstName());
        savedMember.setLastName(req.getLastName());
        savedMember.setMiddleName(req.getMiddleName());
        savedMember.setAddress(req.getAddress());
    }

    private void changeChurch(Member savedMember, UpdateMemberRequest req) {
        if (req.getChurchId() == null) {
            return;
        }
        Church church = churchRepository.findById(req.getChurchId())
                .orElseThrow(() -> new ResourceNotFoundException("Church", req.getChurchId()));
        savedMember.setChurch(church);
        syncRoleRowsToMemberChurch(savedMember, church);
    }

    private void persistBaptism(Member savedMember, UpdateMemberRequest req) {
        if (!BaptismStateRules.isBaptised(req.getIsBaptised())) {
            savedMember.setBaptismRecord(null);
            return;
        }
        BaptismRecord existing = savedMember.getBaptismRecord();
        BaptismRecord baptismRecord = getBaptismRecord(req, existing);
        if (existing == null || existing.getId() == null) {
            savedMember.setBaptismRecord(baptismRecordService.save(baptismRecord));
        } else {
            savedMember.setBaptismRecord(
                    baptismRecordService.update(existing.getId(), baptismRecord));
        }
    }

    /** Soft-delete only flips visibility; canonical contacts stay reserved. */
    MemberEventOutbox.Enqueued softDelete(Member member) {
        scopeGuard.assertMemberWritable(member, "MEMBER_DELETE");
        member.setDeleted(true);
        member.setAdmin(Boolean.FALSE);
        Member saved = memberRepository.save(member);
        cleanRoleRows(saved);
        outboxSupport.enqueueDelete(saved);
        return memberEventOutbox.enqueueMemberDeleted(
                saved.getId(), saved.getUserId(), saved.getTel());
    }

    void processUserUpdatedEvent(UserUpdatedEvent userUpdatedEvent) {
        log.info("Updating the member based on user event");
        String exception = String.format("Member with id: %s not found!",
                userUpdatedEvent.getMemberId());
        Member member = this.memberRepository
                .findById(userUpdatedEvent.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException(exception));
        member.setUserId(userUpdatedEvent.getUserId());
        this.memberRepository.saveAndFlush(member);
    }

    /** Keeps the deacon/elder copies aligned when a member moves church. */
    private void syncRoleRowsToMemberChurch(Member member, Church church) {
        if (member == null || member.getId() == null || church == null) {
            return;
        }
        deaconRepository.findByMemberId(member.getId()).ifPresent(deacon -> {
            deacon.setChurch(church);
            deaconRepository.save(deacon);
        });
        elderRepository.findByMemberId(member.getId()).ifPresent(elder -> {
            elder.setChurch(church);
            elderRepository.save(elder);
        });
    }

    private void cleanRoleRows(Member saved) {
        deaconRepository.findByMemberId(saved.getId()).ifPresent(deaconRepository::delete);
        elderRepository.findByMemberId(saved.getId()).ifPresent(elderRepository::delete);
    }

    private static @NonNull BaptismRecord getBaptismRecord(UpdateMemberRequest memberRequest,
            BaptismRecord baptismRecord) {
        BaptismRecord br = baptismRecord != null ? baptismRecord : new BaptismRecord();
        // Null means no change: a first-name-only patch must keep stored columns.
        if (memberRequest.getWorshipCenter() != null) br.setWorshipCenter(memberRequest.getWorshipCenter());
        if (memberRequest.getDateOfBaptism() != null) br.setDateOfBaptism(memberRequest.getDateOfBaptism());
        if (memberRequest.getSerialNumber() != null) br.setSerialNumber(memberRequest.getSerialNumber());
        if (memberRequest.getBibleVerse() != null) br.setBibleVerse(memberRequest.getBibleVerse());
        if (memberRequest.getBaptisedBy() != null) br.setBaptizedBy(memberRequest.getBaptisedBy());
        if (memberRequest.getRemark() != null) br.setRemark(memberRequest.getRemark());
        return br;
    }

    // Backfills null baptism keys from the stored record so a partial
    // update validates against the merged state, not against raw nulls.
    private static void backfillBaptismKeys(Member savedMember, UpdateMemberRequest req) {
        if (!BaptismStateRules.isBaptised(req.getIsBaptised())) return;
        BaptismRecord existing = savedMember.getBaptismRecord();
        if (existing == null) return;
        if (req.getWorshipCenter() == null) req.setWorshipCenter(existing.getWorshipCenter());
        if (req.getDateOfBaptism() == null) req.setDateOfBaptism(existing.getDateOfBaptism());
        if (req.getSerialNumber() == null) req.setSerialNumber(existing.getSerialNumber());
        if (req.getBibleVerse() == null) req.setBibleVerse(existing.getBibleVerse());
        if (req.getBaptisedBy() == null) req.setBaptisedBy(existing.getBaptizedBy());
        if (req.getRemark() == null) req.setRemark(existing.getRemark());
    }
}
