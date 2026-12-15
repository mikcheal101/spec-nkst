package com.mikkytrionze.churchmanagement.pastor.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.pastor.api.response.PastorResponse;
import com.mikkytrionze.churchmanagement.pastor.application.mapper.PastorMapper;
import com.mikkytrionze.churchmanagement.pastor.api.request.PastorRequest;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;
import com.mikkytrionze.churchmanagement.pastor.domain.model.PastorRole;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.pastor.domain.service.PastorRoleService;
import com.mikkytrionze.churchmanagement.pastor.domain.service.PastorService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.transaction.Transactional;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PastorServiceImpl implements PastorService {

    private final PastorRepository pastorRepository;
    private final ChurchService churchService;
    private final PastorRoleService pastorRoleService;
    private final MemberService memberService;
    private final SecurityUtils securityUtils;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;


    @Override
    public Page<PastorResponse> getPastors(Pageable pageable) {
        log.info("Loading pastors with pageable: {}", pageable);

        Page<Pastor> pastorsPage = pastorRepository.findAll(pageable);

        return pastorsPage.map(PastorMapper::toResponse);
    }

    @Override
    @Cacheable(value = "pastors", key = "#id")
    public PastorResponse getPastorById(Long id) throws IllegalArgumentException {
        log.info("Getting pastor by id: {}", id);

        Pastor pastor = findPastorById(id);

        return PastorMapper.toResponse(pastor);
    }

    @Override
    @Transactional
    public PastorResponse createPastor(PastorRequest pastorRequest) {
        // Assignment-only: the title links an existing member. No member is created here.
        requireAssignmentTarget(pastorRequest);
        securityUtils.assertChurchScope(pastorRequest.getChurchId());

        log.info("Creating a pastor with member id: {} for church {} with roleId: {}",
                pastorRequest.getMemberId(),
                pastorRequest.getChurchId(),
                pastorRequest.getPastorRoleId());

        // get the church
        Church church = churchService.findChurchById(pastorRequest.getChurchId());
        if (church == null) {
            throw new ResourceNotFoundException("Church", pastorRequest.getChurchId());
        }

        // Production role/member lookups throw on missing rows, so those null checks below are a second backstop.
        // Get the pastor's role
        PastorRole pastorRole = pastorRoleService.findPastorRole(pastorRequest.getPastorRoleId());
        if (pastorRole == null) {
            throw new ResourceNotFoundException("PastorRole", pastorRequest.getPastorRoleId());
        }

        // Get member
        Member member = memberService.findMemberById(pastorRequest.getMemberId());
        if (member == null) {
            throw new ResourceNotFoundException("Member", pastorRequest.getMemberId());
        }

        Pastor pastor = Pastor.builder()
                .member(member)
                .pastorRole(pastorRole)
                .church(church)
                .build();

        Pastor saved = pastorRepository.save(pastor);
        enqueueMember(saved);
        return PastorMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @CachePut(value = "pastors", key = "#id")
    public PastorResponse updatePastor(Long id, PastorRequest pastorRequest) throws IllegalArgumentException {
        log.info("Updating a pastor entity with id: {}", id);

        // Assignment-only: the title stays on the same existing member. The link never moves here.
        requireAssignmentTarget(pastorRequest);
        securityUtils.assertChurchScope(pastorRequest.getChurchId());

        // fetch the pastor
        Pastor pastor = findPastorById(id);

        rejectMemberMove(pastor, pastorRequest);

        // update the role
        PastorRole pastorRole = pastorRoleService.findPastorRole(pastorRequest.getPastorRoleId());
        if (pastorRole == null) {
            throw new ResourceNotFoundException("PastorRole", pastorRequest.getPastorRoleId());
        }

        // update the church
        Church church = churchService.findChurchById(pastorRequest.getChurchId());
        if (church == null) {
            throw new ResourceNotFoundException("Church", pastorRequest.getChurchId());
        }

        pastor.setPastorRole(pastorRole);
        pastor.setChurch(church);

        Pastor saved = pastorRepository.save(pastor);
        enqueueMember(saved);
        return PastorMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = "pastors", allEntries = true, beforeInvocation = true)
    public void deletePastorById(Long id) throws IllegalArgumentException {
        log.info("Removing pastor title (INACTIVE) for pastor id: {}. Member record stays.", id);

        Pastor pastor = findPastorById(id);

        // Title becomes inactive. The linked member record is never deleted here.
        pastor.setDeleted(true);

        Pastor saved = pastorRepository.save(pastor);
        enqueueMember(saved);
    }

    private void requireAssignmentTarget(PastorRequest pastorRequest) {
        if (pastorRequest == null) {
            throw new IllegalArgumentException("Assignment data is required!");
        }
        if (pastorRequest.getMemberId() == null) {
            throw new IllegalArgumentException("Member id is required! Assign the title to an existing member.");
        }
        if (pastorRequest.getChurchId() == null) {
            throw new IllegalArgumentException("Church Id is required!");
        }
        if (pastorRequest.getPastorRoleId() == null) {
            throw new IllegalArgumentException("Pastor Role is required!");
        }
    }

    private void rejectMemberMove(Pastor pastor, PastorRequest pastorRequest) {
        Long storedMemberId = pastor.getMember() == null ? null : pastor.getMember().getId();
        if (!Objects.equals(storedMemberId, pastorRequest.getMemberId())) {
            throw new IllegalArgumentException(
                    "Pastor title cannot be moved to another member here.");
        }
    }

    private void enqueueMember(Pastor pastor) {
        if (searchOutboxService != null && pastor.getMember() != null) {
            long version = System.currentTimeMillis();
            searchOutboxService.enqueueUpsert(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                    pastor.getMember().getId(), version, org.slf4j.MDC.get("correlationId"));
        }
    }

    private Pastor findPastorById(Long id) throws IllegalArgumentException, ResourceNotFoundException {
        if (id == null) {
            throw new IllegalArgumentException("Id is required!");
        }

        return pastorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pastor", id));
    }
}
