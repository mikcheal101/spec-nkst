package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Resolves the authoritative leadership/administrator facets for member search documents and
 * hydrated results. Association tables remain authoritative; the derived index never invents roles.
 */
@Component
public class SearchRoleFacetResolver {

    private final PastorRepository pastorRepository;
    private final ElderRepository elderRepository;
    private final DeaconRepository deaconRepository;

    public SearchRoleFacetResolver(PastorRepository pastorRepository,
                                   ElderRepository elderRepository,
                                   DeaconRepository deaconRepository) {
        this.pastorRepository = pastorRepository;
        this.elderRepository = elderRepository;
        this.deaconRepository = deaconRepository;
    }

    public List<String> resolve(Member member) {
        if (member == null || member.getId() == null) {
            return List.of();
        }
        return resolveAll(List.of(member)).getOrDefault(member.getId(), List.of());
    }

    public Map<Long, List<String>> resolveAll(Collection<Member> members) {
        Map<Long, List<String>> rolesByMember = new LinkedHashMap<>();
        if (members == null || members.isEmpty()) {
            return rolesByMember;
        }
        Set<Long> memberIds = new LinkedHashSet<>();
        for (Member member : members) {
            if (member != null && member.getId() != null) {
                memberIds.add(member.getId());
                rolesByMember.put(member.getId(), new java.util.ArrayList<>());
            }
        }
        if (memberIds.isEmpty()) {
            return rolesByMember;
        }

        Set<Long> pastorIds = pastorRepository == null
                ? Set.of() : new LinkedHashSet<>(pastorRepository.findMemberIdsByMemberIdIn(memberIds));
        Set<Long> elderIds = elderRepository == null
                ? Set.of() : new LinkedHashSet<>(elderRepository.findMemberIdsByMemberIdIn(memberIds));
        Set<Long> deaconIds = deaconRepository == null
                ? Set.of() : new LinkedHashSet<>(deaconRepository.findMemberIdsByMemberIdIn(memberIds));

        for (Member member : members) {
            if (member == null || member.getId() == null) {
                continue;
            }
            LinkedHashSet<String> roles = new LinkedHashSet<>();
            if (member.isAdmin()) {
                roles.add("ADMIN");
            }
            if (member.getUserType() != null && !member.getUserType().isBlank()) {
                roles.add(member.getUserType().trim().toUpperCase(Locale.ROOT));
            }
            if (pastorIds.contains(member.getId())) {
                roles.add("PASTOR");
            }
            if (elderIds.contains(member.getId())) {
                roles.add("ELDER");
            }
            if (deaconIds.contains(member.getId())) {
                roles.add("DEACON");
            }
            rolesByMember.put(member.getId(), List.copyOf(roles));
        }
        return rolesByMember;
    }

}
