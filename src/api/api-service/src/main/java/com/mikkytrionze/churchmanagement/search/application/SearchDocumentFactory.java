package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * T049 - projects authoritative rows into derived index documents. Soft-deleted rows are delete
 * intents handled by the dispatcher, never {@code deleted=true} documents.
 */
@Component
public class SearchDocumentFactory {

    private final SearchRoleFacetResolver roleFacetResolver;
    private final ChurchAncestryResolver ancestryResolver;

    public SearchDocumentFactory() {
        this(null, null);
    }

    public SearchDocumentFactory(SearchRoleFacetResolver roleFacetResolver) {
        this(roleFacetResolver, null);
    }

    @Autowired
    public SearchDocumentFactory(SearchRoleFacetResolver roleFacetResolver,
                                 ChurchAncestryResolver ancestryResolver) {
        this.roleFacetResolver = roleFacetResolver;
        this.ancestryResolver = ancestryResolver;
    }

    public SearchDocument church(Church church, long documentVersion) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", church.getId());
        putIfPresent(fields, "name", church.getName());
        putIfPresent(fields, "address", church.getAddress());
        putIfPresent(fields, "status", church.getStatus());
        putIfPresent(fields, "churchType", church.getChurchType());
        ChurchAncestry ancestry = ancestry(church);
        if (ancestry.parentId() != null) {
            fields.put("parentChurchId", ancestry.parentId());
            putIfPresent(fields, "parentChurchName", ancestry.parentName());
        }
        fields.put("pathIds", ancestry.pathIds());
        fields.put("updatedAt", epochMillis(church.getUpdatedAt(), church.getCreatedAt()));
        fields.put("documentVersion", documentVersion);
        return new SearchDocument(SearchEntityType.CHURCH, church.getId(), fields, documentVersion);
    }

    public SearchDocument member(Member member, long documentVersion) {
        return member(member, documentVersion, memberRoles(member));
    }

    public SearchDocument member(Member member, long documentVersion, List<String> roles) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", member.getId());
        String fullName = String.join(" ",
                member.getFirstName() == null ? "" : member.getFirstName(),
                member.getMiddleName() == null ? "" : member.getMiddleName(),
                member.getLastName() == null ? "" : member.getLastName()).trim().replaceAll("\\s+", " ");
        fields.put("fullName", fullName);
        putIfPresent(fields, "firstName", member.getFirstName());
        putIfPresent(fields, "lastName", member.getLastName());
        putIfPresent(fields, "middleName", member.getMiddleName());
        putIfPresent(fields, "tel", member.getTel());
        putIfPresent(fields, "emailAddress", member.getEmailAddress());
        if (member.getChurch() != null) {
            fields.put("churchId", member.getChurch().getId());
            putIfPresent(fields, "churchName", member.getChurch().getName());
        }
        fields.put("roles", roles == null ? List.of() : roles);
        fields.put("isBaptised", member.isBaptised());
        fields.put("updatedAt", epochMillis(member.getUpdatedAt(), member.getCreatedAt()));
        fields.put("documentVersion", documentVersion);
        return new SearchDocument(SearchEntityType.MEMBER, member.getId(), fields, documentVersion);
    }

    private List<String> memberRoles(Member member) {
        if (roleFacetResolver != null) {
            return roleFacetResolver.resolve(member);
        }
        List<String> roles = new ArrayList<>();
        if (member.isAdmin()) {
            roles.add("ADMIN");
        }
        if (member.getUserType() != null && !member.getUserType().isBlank()) {
            roles.add(member.getUserType().trim().toUpperCase(java.util.Locale.ROOT));
        }
        return roles;
    }

    private ChurchAncestry ancestry(Church church) {
        if (ancestryResolver != null && church.getId() != null) {
            return ancestryResolver.resolve(church.getId());
        }
        return ChurchAncestry.fromEntity(church);
    }

    private long epochMillis(LocalDateTime primary, LocalDateTime fallback) {
        LocalDateTime value = primary != null ? primary : fallback;
        return value == null ? System.currentTimeMillis() : value.toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private void putIfPresent(Map<String, Object> fields, String key, Object value) {
        if (value != null) {
            fields.put(key, value);
        }
    }
}
