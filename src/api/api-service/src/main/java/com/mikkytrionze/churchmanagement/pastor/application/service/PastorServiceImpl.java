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
import jakarta.transaction.Transactional;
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
        log.info("Creating a pastor with member id: {} for church {} with roleId: {}",
                pastorRequest.getMemberId(),
                pastorRequest.getChurchId(),
                pastorRequest.getPastorRoleId());

        // get the church
        Church church = churchService.findChurchById(pastorRequest.getChurchId());

        // Get the pastor's role
        PastorRole pastorRole = pastorRoleService.findPastorRole(pastorRequest.getPastorRoleId());

        // Get member
        Member member = memberService.findMemberById(pastorRequest.getMemberId());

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

        // fetch the pastor
        Pastor pastor = findPastorById(id);

        // update the role
        PastorRole pastorRole = pastorRoleService.findPastorRole(pastorRequest.getPastorRoleId());
        pastor.setPastorRole(pastorRole);

        // update the church
        Church church = churchService.findChurchById(pastorRequest.getChurchId());
        pastor.setChurch(church);

        Pastor saved = pastorRepository.save(pastor);
        enqueueMember(saved);
        return PastorMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @CacheEvict(value = "pastors", allEntries = true, beforeInvocation = true)
    public void deletePastorById(Long id) throws IllegalArgumentException {
        log.info("Deleting a pastor entity with id: {}", id);

        Pastor pastor = findPastorById(id);

        pastor.setDeleted(true);

        Pastor saved = pastorRepository.save(pastor);
        enqueueMember(saved);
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
