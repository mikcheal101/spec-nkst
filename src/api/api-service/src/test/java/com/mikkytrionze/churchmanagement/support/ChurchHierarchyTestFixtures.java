package com.mikkytrionze.churchmanagement.support;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;

/** Shared builders for church-hierarchy, scope and assignee test seeding (T002). */
public final class ChurchHierarchyTestFixtures {

    private ChurchHierarchyTestFixtures() {
    }

    public static Church church(Long id, String name, Church parent) {
        return Church.builder()
                .id(id)
                .name(name)
                .address(name + " address")
                .status("ACTIVE")
                .churchType(parent == null ? "PARENT" : "SUB_CHURCH")
                .parentChurch(parent)
                .build();
    }

    public static Member member(Long id, Long userId, String identifier) {
        return Member.builder()
                .id(id)
                .userId(userId)
                .tel(identifier)
                .firstName("Test")
                .lastName("User")
                .build();
    }

    public static UserChurchScope scope(Long userId, Church church) {
        return UserChurchScope.builder()
                .userId(userId)
                .church(church)
                .scopeRole("ADMIN")
                .build();
    }
}
