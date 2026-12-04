# Feature Specification: Church Admin Member Visibility & Scope Isolation

**Feature Directory**: `specs/013-church-admin-member-scoping`

**Feature Branch**: `013-church-admin-member-scoping`

**Created**: 2026-12-04

**Status**: Draft

**Input**: User description: "Covering: (1) excluding the logged-in church admin from their own users/members list when inappropriate; (2) populating the church selector on the add-member form with the churches the church admin manages; (3) preventing a church admin from assigning the deacon and elder role to themselves; (4) scoping a church admin's member visibility to their own church and subchurches rather than all members globally; and (5) allowing a member or elder with member-view permission to view details of a church admin shown in the members table without permission/access errors. Include acceptance criteria and edge cases."

## Clarifications

### Session 2026-12-04

- Q: When is it "inappropriate" for the logged-in church admin to appear in their own users/members list? → A: A church admin is excluded from management-oriented lists whose rows expose actions that could target the viewer themselves (edit, delete, deactivate, make-admin, or role assignment). They remain visible in read-only directory views and on their own profile.
- Q: Which churches must the add-member church selector offer a church admin? → A: Exactly the churches the church admin manages — every assigned church plus its descendant sub-churches — and no church outside that managed scope.
- Q: Does the self-role prohibition apply only to assigning the deacon/elder role, or also to changing or removing it? → A: It covers assigning, changing, and removing a deacon or elder role on the viewer's own record. Any such self-directed role change is prohibited.
- Q: What does "own church and subchurches" mean for member visibility? → A: Every assigned church plus all of its descendant sub-churches at any depth. No global members, no sibling or unrelated churches.
- Q: What may a member or elder with member-view permission see when opening a church admin shown in the members table? → A: A read-only directory view sufficient to identify the person and their church affiliation, including when the administrator has no linked member record. Role, permission, credential, and account-administration controls remain unavailable.
- Q: When a church administrator holds more than one church assignment, is their managed scope the union of all assigned hierarchies or only a single primary one? → A: The union of every assigned hierarchy — each assigned church plus all of its descendants — with no assignment meaning no access.
- Q: When a viewer is not permitted to see a member or church-administrator detail, does the system reveal that the record exists? → A: No. An out-of-scope record returns the same non-disclosing response as a record that does not exist; only an in-scope record known to be absent may be reported as not found.
- Q: Does the prohibition on self-assigning deacon or elder roles apply to all users or only church administrators? → A: Every user — no one may assign, change, or remove a deacon or elder role on their own record, regardless of their current role.
- Q: Does the self-role prohibition extend to other roles or permissions? → A: The constitution prohibits any self-directed role, permission, scope, or assignment mutation. This feature's mandatory minimum is deacon/elder, but the implementation MUST also reject self-directed changes to any other role or direct permission through the governance endpoints.
- Q: Which church administrators may a member or elder with member-view permission open from the members table? → A: Only those within the viewer's existing member-visibility scope — their permitted church scope as already defined by that permission.
- Q: What scale must the scoped member lists and church selector support while meeting the response target? → A: Up to 100 churches and 10,000 members per managed hierarchy.
- Q: Which permission key denotes "member-view permission", and what does it grant? → A: `MEMBERS:VIEW` grants the read-only directory projection; the management member detail remains `MEMBERS:READ`. The `/members` route accepts either permission so existing management users are not locked out; the list API itself continues to require `MEMBERS:VIEW`, which every canonical role holding `MEMBERS:READ` also holds.
- Q: Does the empty auth governance list apply to every non-super-administrator? → A: No. Only a non-super-administrator church administrator sees the governance list as unavailable; pastors, treasurers, and other non-super-administrator roles keep their existing user-list behavior.
- Q: Do deacon and elder lists follow the same managed scope as member lists? → A: Yes. Deacon and elder list, search, and detail responses use the same managed scope and the same non-disclosing not-found response.
- Q: How is a legacy self-assigned deacon or elder role made detectable to an authorized reviewer? → A: Deacon and elder list rows remain available only to principals holding `DEACONS:VIEW`/`ELDERS:VIEW` within their managed scope (detail requires `DEACONS:READ`/`ELDERS:READ`), and the legacy condition is reviewable by a principal holding the audit-read authority (`SETTINGS:READ` or `ROLES:READ`); rows carry `roleAuditProvenance` = `VERIFIED` when the api-service audit trail records an independent `USER_ROLE_ASSIGNED` actor for that holder, otherwise `UNVERIFIED`, and the record is never deleted or rewritten.
- Q: Which permission keys grant the "audit-read authority" used to review legacy self-assigned roles? → A: `SETTINGS:READ` or `ROLES:READ`, the same authorities the existing `GET /api/v1/audit-logs` endpoint accepts (its `can_read_settings`/`can_read_roles` aliases remain legacy aliases). No new permission key is introduced.
- Q: What is a "management viewer" in this feature? → A: A non-super-administrator caller holding any authority a management row exposes (`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE`).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See Only Members Within the Churches I Manage (Priority: P1)

As a church administrator, I want every member list, search result, count, and member detail I can reach to be limited to the churches I manage and their sub-churches, so that I cannot see or act on members belonging to other churches or unrelated parts of the organization.

**Why this priority**: Unrestricted member visibility is a cross-church data exposure and a direct violation of least-privilege access. It is the highest-risk issue in this feature because it affects every member record, not just one screen.

**Independent Test**: Can be fully tested by assigning an administrator to a parent church with sub-churches while a separate peer church is governed by another administrator, then verifying that lists, searches, totals, and direct detail links return only the managed hierarchy and never the peer church or unrelated members.

**Acceptance Scenarios**:

1. **Given** a church administrator manages a parent church with sub-churches, **When** they open the members list, **Then** every row belongs to the managed parent church or one of its descendant sub-churches, and no member from any other church appears.
2. **Given** a church administrator's member list spans multiple pages, **When** they page through results, **Then** every page and the displayed total reflect only members in the managed scope, with no out-of-scope member revealed by paging.
3. **Given** a church administrator searches by name, phone, or other member attribute, **When** results are returned, **Then** only matching members in the managed scope are shown.
4. **Given** a church administrator filters or sorts the member list, **When** the list is recalculated, **Then** filters and totals remain limited to the managed scope.
5. **Given** a church administrator requests a member that belongs to a church outside their managed scope, **When** the request is processed — including through a direct link or manual request rather than the normal interface — **Then** access is denied, no member data is disclosed, and no state changes.
6. **Given** a church administrator's managed church has deeply nested descendants, **When** they view members, **Then** members of every descendant level are included and members of the parent's peers are not.
7. **Given** a church administrator has no church assigned, **When** they open the members area, **Then** they see an explicit empty/no-access state and no members from any church.
8. **Given** a member is moved from a church inside a church administrator's scope to one outside it, **When** the administrator next views the list or detail, **Then** that member is no longer visible and cannot be opened.
9. **Given** the same member is visible to a higher-authority administrator with broader scope, **When** that user views members, **Then** their broader authorized visibility is preserved and is not reduced by the church-admin rule.
10. **Given** a church administrator attempts to widen their scope by supplying a different church identifier in a search, filter, or detail request, **When** the request is processed, **Then** the supplied identifier does not grant access and the managed scope still applies.
11. **Given** a church administrator's assignment changes while they are signed in, **When** they next load scoped data, **Then** the new scope is honored and records from a removed scope are no longer shown.
12. **Given** an out-of-scope access attempt is denied, **When** the denial is complete, **Then** the response is consistent and non-disclosing, and no member record is created, changed, or deleted.

---

### User Story 2 - Choose Only Churches I Manage When Adding a Member (Priority: P1)

As a church administrator adding a member, I want the church selector to offer exactly the churches I manage, so that I can assign the member to a valid church in my hierarchy without seeing or selecting churches outside my authority.

**Why this priority**: If the selector shows churches the administrator cannot use — or omits valid sub-churches — member creation either fails or files people under the wrong church. It directly blocks the primary onboarding workflow and can leak the existence of unrelated churches.

**Independent Test**: Can be fully tested by signing in as an administrator of a parent church with several sub-churches, opening the add-member form, and verifying that the selector returns the full managed hierarchy, excludes all unmanaged churches, and blocks submission when no valid church is chosen.

**Acceptance Scenarios**:

1. **Given** a church administrator manages a parent church with sub-churches, **When** they open the church selector on the add-member form, **Then** it offers every assigned church and all descendant sub-churches.
2. **Given** the managed hierarchy contains more churches than a single result batch, **When** the administrator searches or pages through the selector, **Then** all managed churches remain reachable and no unmanaged church appears.
3. **Given** a church exists outside the administrator's managed scope, **When** the selector loads or the administrator searches for it, **Then** it is not offered as a selection.
4. **Given** the administrator attempts to submit a member with a church outside their managed scope — including by manipulating the request rather than using the selector — **When** the submission is processed, **Then** creation is rejected, no member is created, and the church field is identified as invalid.
5. **Given** the administrator manages no churches, **When** they open the add-member form, **Then** the selector shows an explicit no-managed-churches state and member creation is blocked with guidance.
6. **Given** an administrator edits an existing member whose church is within their managed scope, **When** the form opens, **Then** the current church is shown as selected even if it is not in the first result batch.
7. **Given** results contain churches with similar names, **When** the administrator reviews them, **Then** each result shows enough context — such as name, address, and parent church — to distinguish the correct one.
8. **Given** no church is selected, **When** the administrator attempts to save the member, **Then** submission is blocked, the church field is identified as required, focus moves to it, and all other entered values are preserved.
9. **Given** the administrator's church assignment changes, **When** they reopen the add-member form, **Then** the selector reflects the updated managed set.

---

### User Story 3 - Prevent Anyone From Giving Themselves a Deacon or Elder Role (Priority: P1)

As any user, I must not be able to assign, change, or remove a deacon or elder role on my own record, so that I cannot elevate or reshape my own authority and so that role changes always come from an independent authorized actor.

**Why this priority**: Self-role assignment is a privilege-escalation path. It must be closed for every user regardless of which screen or request path is used, because hiding the action in the interface alone is not sufficient.

**Independent Test**: Can be fully tested by signing in as a church administrator and as an ordinary member, attempting to give themselves deacon and then elder through every available path, verifying each attempt is rejected with no role or permission change, and then verifying another authorized actor can still make the assignment.

**Acceptance Scenarios**:

1. **Given** any user is viewing their own record, **When** they attempt to assign themselves the deacon role, **Then** the action is rejected with a clear explanation, the role is not assigned, and no other record changes.
2. **Given** any user is viewing their own record, **When** they attempt to assign themselves the elder role, **Then** the action is rejected with a clear explanation, the role is not assigned, and no other record changes.
3. **Given** a user already holds a deacon or elder role, **When** they attempt to change or remove that role from their own record, **Then** the change is rejected and the existing role remains unchanged.
4. **Given** the prohibited action is attempted through a direct request instead of the normal interface, **When** it is processed, **Then** it is denied, no role or permission is granted, and no audit record claims the change succeeded.
5. **Given** a church administrator assigns a deacon or elder role to another eligible person in their managed scope, **When** the assignment is submitted, **Then** it succeeds subject to the existing eligibility and scope rules.
6. **Given** an independent authorized actor, such as a higher-authority administrator, assigns a deacon or elder role to the church administrator, **When** the assignment is submitted, **Then** it is evaluated under that actor's authority and is not blocked merely because the target is a church administrator.
7. **Given** two requests attempt to assign the same self-directed role at nearly the same time, **When** they are processed, **Then** both are denied and no role is granted.
8. **Given** a legacy record already shows a user holding a self-assigned deacon or elder role, **When** they use the system, **Then** the existing record is not silently deleted, but no new self-directed role change is allowed and the condition is visible to a principal holding the audit-read authority (`SETTINGS:READ` or `ROLES:READ`).
9. **Given** any user attempts to assign, change, or remove any other role or direct permission on their own account through a governance endpoint, **When** it is processed, **Then** the action is rejected with the same clear, non-disclosing denial, no role or permission changes, and no success audit.

---

### User Story 4 - Keep My Own Account Out of Lists Where It Should Not Appear (Priority: P2)

As a church administrator, I do not want my own account presented as a manageable row in users/members lists where the available actions could be applied to me, so that I cannot accidentally edit, delete, deactivate, or re-role myself from a list, and so the list reflects the people I am meant to manage.

**Why this priority**: Self-targeted actions from a management list are a usability and safety problem that can lead to self-lockout or accidental privilege changes. It is lower priority than scope isolation and role self-assignment because it is primarily a guardrail around actions that should also be independently blocked.

**Independent Test**: Can be fully tested by signing in as a church administrator, opening each management-oriented users/members list, verifying the administrator's own row is absent while all other in-scope people remain, and verifying direct self-targeted actions are still denied.

**Acceptance Scenarios**:

1. **Given** a church administrator is signed in, **When** they open a management-oriented members or users list that exposes self-targetable actions, **Then** their own account is not shown as a row and the displayed count matches the visible manageable set.
2. **Given** the administrator is the only person in the managed scope, **When** they open that management list, **Then** an explicit empty state is shown rather than a list containing only themselves.
3. **Given** the administrator searches for their own name in a management list, **When** results are returned, **Then** their own account is not presented as a manageable row.
4. **Given** a read-only directory or public-facing member view exists, **When** the administrator appears in it, **Then** their presence is governed by that view's own rules and is not removed solely by this feature.
5. **Given** another administrator or member exists in the same scope, **When** the list is shown, **Then** those people remain visible and manageable as before.
6. **Given** the administrator attempts a self-targeted action through a direct request or link, **When** the action is processed, **Then** it is denied and no self-change occurs, regardless of whether the row was hidden.
7. **Given** a higher-authority administrator views the same list, **When** it loads, **Then** they can still see and manage the church administrator's account according to their broader authority.

---

### User Story 5 - Open a Church Administrator's Details Without an Access Error (Priority: P2)

As a member or elder who has permission to view members, I want to open the details of a church administrator shown in the members table and see a clear read-only profile, so that I can identify and contact the right person without hitting a confusing permission or not-found error.

**Why this priority**: A broken detail view blocks a basic directory task and makes the member table unreliable. It is lower priority than the scoping and privilege fixes because it is a read-only usability defect rather than a data-exposure or escalation path.

**Independent Test**: Can be fully tested by signing in as a member and as an elder who each hold member-view permission, opening a church administrator's row from the members table, and verifying a read-only profile loads — including for an administrator with no linked member record — with no privileged controls.

**Acceptance Scenarios**:

1. **Given** a member with member-view permission sees a church administrator in the members table, **When** they open that row, **Then** a read-only detail view loads with the administrator's identifying and church-affiliation information and no permission error.
2. **Given** an elder with member-view permission sees the same row, **When** they open it, **Then** the same read-only view loads with no permission error.
3. **Given** the church administrator has no linked member record, **When** an authorized viewer opens `GET /api/v1/members/directory/by-user/{userId}` (directly or from an authorized governance/assignment surface), **Then** a limited read-only view is shown instead of a not-found or access error.
4. **Given** the detail view is open, **When** the viewer inspects the page, **Then** role, permission, credential, and account-administration controls are absent or clearly unavailable, and the viewer cannot mutate the administrator's account.
5. **Given** a viewer lacks member-view permission, **When** they attempt to open the same row, **Then** access is denied with a consistent, non-disclosing response and no data is revealed.
6. **Given** the church administrator belongs to a church outside the viewer's existing member-visibility scope, **When** the viewer opens the row, **Then** access is denied consistently rather than returning a partial or misleading profile.
7. **Given** the administrator's record changes or is removed while the view is open, **When** the viewer refreshes, **Then** they see the updated information or a clear, accurate message rather than a permission error caused by the administrator's role.
8. **Given** the viewer returns to the members table, **When** they navigate back, **Then** their previous search, filter, sort, and page are preserved.

---

### Edge Cases

- What happens when a church hierarchy has many levels and a member sits at the deepest descendant level? They MUST be included; no level is silently cut off.
- What happens when a church is moved, renamed, or re-parented between the administrator's scope and another scope? Visibility and selector membership MUST follow the authoritative hierarchy on the next request, with no stale access.
- What happens when the administrator's church assignment is removed entirely while they are signed in? They MUST fall back to a no-scope state and MUST NOT gain broader access.
- What happens when two administrators share a church or one manages a descendant of the other? Each MUST see exactly their own authorized hierarchy; overlap MUST NOT merge their scopes.
- What happens when a church administrator holds more than one assignment, including overlapping hierarchies? The managed scope MUST be the union of the assigned churches and all their descendants, de-duplicated, and MUST NOT extend beyond them.
- What happens when an out-of-scope member is requested by guessed or sequential identifier? The request MUST be denied consistently and MUST NOT reveal whether the record exists.
- What happens when scope filtering is combined with search, sort, filter, and pagination? The scoped set MUST be enforced before results are counted or paged, so no page or total leaks an out-of-scope record.
- What happens when a member or elder with member-view permission opens the profile of an administrator who has been disabled or deleted? The viewer MUST see a clear, accurate state or denial, not a generic permission error caused by the account's role.
- What happens when a church administrator has multiple roles and one of them is deacon or elder? The self-role prohibition MUST apply to the self-directed change of those roles without affecting unrelated roles.
- What happens when the same person is both a member and an administrator? The read-only detail view MUST work, while self-targeted management actions remain blocked.
- What happens when the only church in a managed scope is deleted? The administrator MUST see an empty state and MUST NOT see global members.
- What happens when a request is retried or submitted twice? Duplicate submissions MUST NOT create duplicate members or role assignments, and the outcome MUST be reported once.
- What happens when scope or permission data cannot be resolved? Access MUST fail closed with a consistent denial, and no fallback to global visibility is allowed.
- What happens when the interface and the underlying authority disagree because of stale client state? The authoritative result MUST win, and the user MUST be shown the corrected state.
- What happens when a managed hierarchy approaches the supported limit of 100 churches and 10,000 members? Lists and the selector MUST remain paginated and responsive within the 2-second target, and no out-of-scope record may appear.
- What happens for keyboard-only and assistive-technology users? The selector, lists, detail view, and denial messages MUST be operable, announced, and meet WCAG 2.1 AA.

## Requirements *(mandatory)*

### Functional Requirements

**Member visibility scoping**

- **FR-001**: The system MUST limit every member list, search result, total count, and member detail available to a church administrator to the union of the administrator's assigned churches and all of their descendant sub-churches at any depth.
- **FR-002**: The system MUST exclude all members belonging to churches outside the administrator's managed scope from lists, search results, counts, summaries, and detail responses.
- **FR-003**: The system MUST enforce the managed scope before results are counted, filtered, or paged, so that no page or total discloses an out-of-scope member.
- **FR-004**: The system MUST deny access to an out-of-scope member when requested directly, including by a guessed identifier or a manual request, without disclosing whether the member exists.
- **FR-005**: The system MUST ignore or reject client-supplied church, scope, or identifier values that would widen a church administrator's visibility beyond their managed scope.
- **FR-006**: The system MUST preserve broader authorized visibility for higher-authority users, such as a super administrator, without applying the church-admin restriction to them.
- **FR-007**: The system MUST fail closed when scope cannot be resolved, denying access rather than falling back to a global or broader view.
- **FR-008**: The system MUST reflect scope changes on subsequent requests, so that members leaving the scope disappear and members entering it appear without stale access.
- **FR-009**: The system MUST apply the scoped set consistently to any summarized or dashboard count of members shown to a church administrator.
- **FR-046**: The system MUST limit deacon and elder list, search, and detail responses available to a church administrator to the same managed scope defined by FR-001, applying the scope before counting or paging, and MUST return the same non-disclosing not-found response for an out-of-scope deacon or elder as for a nonexistent one.

**Church selector for member creation**

- **FR-010**: The add-member church selector MUST offer exactly the churches within the signed-in church administrator's managed scope: the union of every assigned church and all of their descendant sub-churches.
- **FR-011**: The selector MUST NOT offer any church outside the administrator's managed scope, including through search or paging.
- **FR-012**: The selector MUST keep all managed churches reachable when the managed set exceeds a single result batch, preserving the entered query and current selection while more results load.
- **FR-013**: Each selector result MUST show enough context — at minimum church name plus available address and parent-church information — to distinguish similarly named churches.
- **FR-014**: The system MUST reject member creation when the selected church is outside the administrator's managed scope, even if the request bypasses the interface, and MUST create no member in that case.
- **FR-015**: The system MUST require a church selection before a member can be saved and MUST identify the church field when it is missing.
- **FR-016**: When the administrator manages no churches, the selector MUST show an explicit no-managed-churches state and member creation MUST remain blocked.
- **FR-017**: When editing an existing in-scope member, the system MUST show that member's current church as selected even if it is not in the first result batch.
- **FR-018**: The selector MUST remain usable by keyboard and assistive technology, with announced results, selection state, loading state, empty state, and error state.

**Self-role assignment prohibition**

- **FR-019**: The system MUST prevent any user from assigning the deacon role to their own record.
- **FR-020**: The system MUST prevent any user from assigning the elder role to their own record.
- **FR-021**: The system MUST prevent any user from changing or removing a deacon or elder role on their own record.
- **FR-022**: The system MUST enforce the self-role prohibition for every user regardless of the path used — normal interface, direct request, retry, or concurrent submission — and MUST make no role or permission change when denied.
- **FR-023**: The system MUST return a clear, non-disclosing explanation for a denied self-role change and MUST NOT record the denied attempt as a successful change.
- **FR-024**: The system MUST continue to allow an independent authorized actor to assign, change, or remove deacon and elder roles for any user, including a church administrator, subject to that actor's own authority and scope.
- **FR-025**: The system MUST continue to allow a church administrator to assign deacon and elder roles to other eligible people within their managed scope.
- **FR-026**: The system MUST NOT silently delete pre-existing self-assigned role records; it MUST prevent new self-directed changes and MUST make the condition detectable by a principal holding the audit-read authority (`SETTINGS:READ` or `ROLES:READ`). The deacon/elder lists MUST show each role holder's linked user id, and the authoritative audit trail MUST be queryable by `USER_ROLE_ASSIGNED` with actor and target filters applied in the database before pagination — the api-service audit trail for deacon/elder records and the auth audit log for governance role assignments — so a reviewer can identify legacy self-assigned records; a legacy record with no recorded assignment provenance MUST be reported as unverified rather than assumed valid.

**Self-exclusion from management lists**

- **FR-027**: The system MUST exclude a management viewer's own account from management-oriented member and user lists whose rows expose actions that could target the viewer, including edit, delete, deactivate, make-admin, and role assignment, and including the church-filtered member list. A management viewer is a non-super-administrator caller holding any authority a management row exposes (`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE`). For the auth governance list, this rule applies only to a non-super-administrator church administrator; pastors, treasurers, and other non-super-administrator roles keep their existing user-list behavior.
- **FR-028**: The system MUST keep the management viewer's own account out of searches within those management lists and MUST keep displayed counts consistent with the manageable set.
- **FR-029**: The system MUST show an explicit empty state when the management viewer is the only person in a management list's scope.
- **FR-030**: The system MUST NOT remove the administrator from the dedicated read-only directory or profile view solely because of this rule. This read-only surface is the `GET /api/v1/members/{id}/directory` projection only; management list, search, and church-filtered responses are not read-only directory views and continue to return the management projection.
- **FR-031**: The system MUST continue to show and manage the administrator's account for a higher-authority administrator with the appropriate authority.
- **FR-032**: The system MUST deny self-targeted management actions even when attempted directly, so that hiding the row is a usability measure and not the only control.

**Church administrator detail viewing**

- **FR-033**: A member or elder holding member-view permission MUST be able to open a read-only detail view for a church administrator shown in the members table without receiving a permission or access error.
- **FR-034**: The dedicated read-only `GET /api/v1/members/{id}/directory` projection MUST show enough identifying and church-affiliation information for the viewer to recognize and contact the administrator, while withholding role, permission, credential, and account-administration controls. The management `MemberResponse` used by list, search, and church-filtered endpoints is unchanged and is not the read-only projection.
- **FR-035**: When the church administrator has no linked member record, the system MUST show a limited read-only view at `GET /api/v1/members/directory/by-user/{userId}` — reached directly or from an authorized governance/assignment surface — rather than a not-found or access error.
- **FR-036**: The system MUST deny the detail view to viewers without member-view permission using a consistent, non-disclosing response.
- **FR-037**: The system MUST deny the detail view when the administrator is outside the viewer's existing member-visibility scope.
- **FR-038**: The system MUST return the same non-disclosing response for a record that does not exist and a record that exists outside the viewer's existing member-visibility scope, and MUST NOT reveal which condition applies; only an in-scope record known to be absent may be reported as not found.
- **FR-039**: The system MUST preserve the viewer's members-table search, filter, sort, and page when they return from the detail view.

**Cross-cutting**

- **FR-040**: The system MUST apply all scope, self-exclusion, and self-role rules consistently across list, search, detail, count, and creation surfaces.
- **FR-041**: The system MUST NOT disclose member existence, church membership, or role information through error messages, counts, or timing differences when access is denied.
- **FR-042**: The system MUST record security-relevant denials and role changes in a way that supports later review, without recording credentials or unnecessary personal data.
- **FR-043**: The system MUST keep existing member-onboarding, church-selection, and sub-church administration behavior working for users and scopes not affected by these changes.
- **FR-044**: The system MUST meet WCAG 2.1 AA for the affected selector, lists, detail view, and denial/empty states.
- **FR-045**: The system MUST reject any self-directed role or direct-permission mutation through the auth governance endpoints, not only `DEACON`/`ELDER`, with no role, permission, session, or audit-success change; `DEACON`/`ELDER` remain the mandatory minimum for this feature.

### Key Entities *(include if feature involves data)*

- **Church Administrator**: A signed-in user with administrative responsibility for one or more church hierarchies. Key attributes: the set of assigned churches, the union of their descendant churches, and their own user/member identity.
- **Managed Church Scope**: The union of every assigned church plus all of its descendant sub-churches at any depth, de-duplicated where hierarchies overlap. It defines what the administrator may see, select, and administer.
- **Church**: A unit in a parent/child hierarchy with a name, address, and parent relationship. Used for scoping member visibility and church selection.
- **Member**: A person record belonging to a church, with identifying and contact details. Visibility and selection depend on the viewer's managed scope.
- **Church Administrator Account**: The sign-in identity and roles held by a church administrator, which must be excluded from management lists where self-targeted actions exist.
- **Deacon Role / Elder Role**: Assignable roles that no user may grant, change, or remove on their own record.
- **Member-Viewing Principal**: A member or elder holding permission to view member records, who may open a read-only church-administrator profile only for administrators within their existing member-visibility scope.
- **Management Viewer**: A non-super-administrator caller who holds any authority a management row exposes (`MEMBERS:UPDATE`/`DELETE`, `DEACONS:CREATE`/`UPDATE`, `ELDERS:CREATE`/`UPDATE`, or `CHURCH:UPDATE`); only a management viewer is subject to self-exclusion from management lists.
- **Directory Viewer**: A member-viewing principal (`MEMBERS:VIEW`) who opens the read-only directory projection for a church administrator; the projection carries identity, contact, and minimal church affiliation with `readOnly = true`, and never management, role, permission, credential, or account-status fields.
- **Governance List**: The auth-service `listUsers` surface consumed by `Admins.tsx`; a super administrator sees every account, while a non-super-administrator church administrator receives no rows and the page renders the explicit governance-unavailable state.
- **Role Assignment**: The relationship between a person and a deacon or elder role, with the assigning actor, target, scope, and effective state.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of member list, search, count, and detail responses for a church administrator contain only records from the union of their assigned churches and those churches' descendants across the test hierarchy.
- **SC-002**: 0 out-of-scope member records are exposed in negative-access tests, including direct-identifier, paged, filtered, and manipulated-request cases.
- **SC-003**: 100% of churches offered by the add-member selector for a church administrator are within their managed scope, and 100% of managed churches are reachable through search and paging.
- **SC-004**: 100% of self-directed role and direct-permission assignment, change, and removal attempts are rejected with no role, permission, session, or membership state change.
- **SC-005**: 0 self-targeted management actions succeed from a management list, including when attempted through a direct request.
- **SC-006**: 100% of tested member and elder viewers with member-view permission can open a church administrator's detail view — including an administrator with no linked member record — without a permission or access error.
- **SC-007**: Authorized viewers without member-view permission are denied 100% of the time with a consistent, non-disclosing response.
- **SC-008**: Church administrators can complete the add-member task with the correct church on the first attempt in at least 95% of tested attempts.
- **SC-009**: Member list and church-selector results are visible to users within 2 seconds for managed hierarchies of up to 100 churches and 10,000 members in the test environment.
- **SC-010**: 0 regressions are observed in the existing member-onboarding, church-selection, and sub-church administration journeys covered by prior features.
- **SC-011**: All affected screens and states pass WCAG 2.1 AA checks for keyboard operation, announced state changes, focus visibility, and contrast.
- **SC-012**: Security review confirms no unresolved high or critical finding related to cross-church visibility, self-elevation, or unauthorized profile access.
- **SC-013**: 100% of out-of-scope detail requests are indistinguishable from requests for nonexistent records in response status, user-visible message, and returned data.
- **SC-014**: 100% of self-directed role and direct-permission mutations outside `DEACON`/`ELDER` are rejected with the same denial contract, and legacy self-assigned `DEACON`/`ELDER` records are reviewable without being deleted.
- **SC-015**: 100% of deacon and elder list, search, and detail responses for a church administrator contain only records from the managed scope, and every out-of-scope or missing deacon/elder id returns the same non-disclosing response.

## Constitution Exception

### CE-013-01 — Tailwind CSS migration deferred (effective 2026-12-04)

| Field | Value |
|-------|-------|
| Exception ID | `CE-013-01` |
| Principle | I. Architecture Boundaries & Stack Integrity |
| Requirement | `constitution.md:31` — the web frontend MUST be built with React, TypeScript, and Tailwind CSS |
| Current state | `src/web/package.json` has no Tailwind dependency; `src/web/` uses plain CSS |
| Scope | `src/web/` only; this feature adds no CSS framework or runtime dependency |
| Rationale | `013` is a security and authorization-scoping feature; retrofitting Tailwind inside it would mix a platform-wide UI migration into security work and inflate the change and risk surface. The deviation is pre-existing and confined to presentation. |
| Risk assessment | Low — no new styling system, runtime dependency, data model, or security behavior; the app already uses plain CSS; Playwright accessibility and responsive journeys cover layout and states. |
| Effective | 2026-12-04 |
| Expiry | 2027-06-30 |
| Owner | Platform Web Lead (feature owner, `013-church-admin-member-scoping`) |
| Remediation | A dedicated follow-up spec migrates `src/web/` to Tailwind and closes this entry; remove the entry earlier if that spec completes before expiry, and re-review before the expiry date. |
| Constitution change | Exception recorded in the `.specify/memory/constitution.md` **Constitution Exception Register** as `CE-013-01`; no principle text is amended |

This exception is registered in the authoritative Exception Register and cites the same owner,
rationale, risk assessment, expiry, and remediation. It is the only constitution exception claimed
by `013`; all other principles pass on their own. After the follow-up migration spec completes, this
entry is removed and Principle I must pass without an exception.

## Assumptions

- The church hierarchy is a parent/child structure, and "sub-churches" means every descendant at any depth, not only immediate children.
- A church administrator may be assigned to one or more church hierarchies; for scope purposes the managed scope is the union of every assigned church and its descendants, with overlapping hierarchies de-duplicated.
- Higher-authority users such as super administrators retain their existing broader visibility and management authority.
- A member-view permission already exists and is the permission used by members and elders to view member records; its existing church-scope rules define which administrators those viewers may open and are not widened by this feature.
- Deacon and elder roles are existing assignable roles; their eligibility rules and church-scope rules remain as already defined by the platform.
- The self-role prohibition applies to every user, not only church administrators.
- A church administrator may or may not have a linked member record; both cases must work for read-only detail viewing.
- "Management-oriented lists" means lists whose rows expose actions that could target the viewer; read-only directories and the user's own profile are outside that definition.
- The feature is a delta on top of the existing member-onboarding and sub-church administration behavior and must not regress it.
- No new member, church, or role data is introduced; the feature changes who can see and act on existing records.
- The supported scale is up to 100 churches and 10,000 members per managed hierarchy; larger hierarchies are outside this feature's performance target.
- Pre-existing self-assigned deacon or elder records are not automatically removed; they are surfaced for review and cannot be extended by self-directed changes.
- Out-of-scope access attempts are expected to be rare but must be handled securely and consistently rather than assumed away.
- Existing authentication, session, and permission-evaluation behavior remains the source of authority for who the viewer is and what they may do.
