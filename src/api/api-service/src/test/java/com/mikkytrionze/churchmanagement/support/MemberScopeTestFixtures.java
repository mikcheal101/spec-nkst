package com.mikkytrionze.churchmanagement.support;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;

import java.util.List;

/**
 * Shared seeding shape for the member-scoping stories (T002): two disjoint hierarchies
 * ({@code A -> A1 -> A1a} and peer {@code B}), one member per church, one explicit
 * {@link UserChurchScope} grant and one active {@link SubChurchAdminAssignment}.
 */
public final class MemberScopeTestFixtures {

    private MemberScopeTestFixtures() {
    }

    public static Church parent(String name) {
        return ChurchHierarchyTestFixtures.church(null, name, null);
    }

    public static Church child(Church parent, String name) {
        return ChurchHierarchyTestFixtures.church(null, name, parent);
    }

    public static Member member(Church church, String firstName, String phone) {
        return Member.builder()
                .church(church)
                .firstName(firstName)
                .lastName("Member")
                .tel(phone)
                .build();
    }

    public static UserChurchScope scope(Long userId, Church church) {
        return ChurchHierarchyTestFixtures.scope(userId, church);
    }

    public static SubChurchAdminAssignment activeAssignment(Long userId, Church church, Long assignedBy) {
        return SubChurchAdminAssignment.builder()
                .church(church)
                .assigneeUserId(userId)
                .assignedByUserId(assignedBy)
                .status(SubChurchAdminAssignment.Status.ACTIVE)
                .scopeType("SUB_CHURCH_HIERARCHY")
                .actionType(SubChurchAdminAssignment.ActionType.ASSIGN)
                .correlationId("fixture-correlation")
                .build();
    }

    /** The {@code A -> A1 -> A1a} hierarchy in parent-first order. */
    public static List<Church> hierarchyA() {
        Church a = parent("A");
        Church a1 = child(a, "A1");
        Church a1a = child(a1, "A1a");
        return List.of(a, a1, a1a);
    }
}
