# Data Model: Portal UX Leadership Fixes

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md
**Date**: 2026-12-14
**Language**: ASD-STE100. Short sentences. Active voice.

No new store. No new microservice. All changes reuse existing tables and endpoints. This file defines fields, rules, and state moves only.

## Entity 1: Portal User

- What it is: Signed-in web portal actor with role claims.
- Fields:
  - id: stable user key.
  - fullName: display name.
  - email: contact, may be empty for some roles.
  - phoneNumber: contact string.
  - role: one of SUPER_ADMIN, church admin, other authorized roles.
  - authorizedChurchSubtree: server-derived scope. Never trust client input.
  - accountStatus: ACTIVE or DISABLED.
- Relationships: owns Member records through church scope; owns Leadership Assignment actions through permission checks.
- Validation: server checks role and scope on each protected call. Missing or bad claims deny the call.
- State moves: ACTIVE to DISABLED by authorized admin; DISABLED to ACTIVE by authorized admin. Credential reset does not change status.

## Entity 2: Member

- What it is: Church member record.
- Fields:
  - id: stable member key.
  - fullName: required.
  - phoneNumber: required. Rule: 7 to 15 digits with optional leading plus after strip of spaces, dashes, parentheses. Letters always fail.
  - email: optional. Blank or whitespace-only input becomes null before validation and before save. Format check runs only when a non-empty value exists.
  - churchId: required. Must sit inside the creator authorized subtree.
  - leadershipTitle: optional link to Leadership Assignment. Null means no title.
- Relationships: belongs to one Church. May hold zero or one active Leadership Assignment at a time in this fix.
- Validation:
  - Reject blank phone. Reject bad phone with clear error.
  - Accept blank, omitted, or null email. Never store empty string.
  - Cross-tenant churchId fails closed with exact error and zero side effects.
- State moves: create (phone + church + name) → active; update contact fields; no state loss for existing records when new rules apply.

## Entity 3: Leadership Assignment

- What it is: Title link on an existing member. No new account creation in this fix.
- Fields:
  - id: stable assignment key.
  - memberId: existing member. Required.
  - title: PASTOR, ELDER, DEACON, or other approved title. Required.
  - churchId: scope of the title. Required. Must sit inside the assigner authorized subtree.
  - status: ACTIVE or INACTIVE. Removal sets INACTIVE. Never deletes the member.
  - history: keeps prior ACTIVE and INACTIVE rows for audit.
- Relationships: links one Member to one Church scope with one title.
- Validation: assigner must hold independent authority. Target member must exist in scope. Self-assignment denied.
- State moves: none → ACTIVE on assign; ACTIVE → INACTIVE on remove; INACTIVE → ACTIVE on re-assign. Member record always stays.

## Entity 4: Temporary Credential

- What it is: Generated password shown once after member create.
- Fields:
  - value: generated string. Display only.
  - expiresAt: timestamp. Display with credential.
  - copied: true after Copy action. Clipboard only.
  - acknowledged: true after "I have saved it". Dismisses modal only.
- Relationships: belongs to the new Member. Never replaces the creator session.
- Validation: creator token stays unchanged through copy and close. No session write from new member data.
- State moves: issued → displayed → copied → acknowledged. No logout at any step.

## Entity 5: Church and Sub-Church

- What it is: Hierarchy node.
- Fields:
  - id: stable church key.
  - name: display name (example ALAGOMEJI).
  - parentId: null for top church, else parent key.
  - administrators: list of assigned admins.
  - members: list of member keys.
  - leaders: derived from ACTIVE Leadership Assignments.
- Relationships: parent holds sub-churches. Sub-church links to parent.
- Validation: parent must exist and sit in scope. No cycles. Omitted parentId on PATCH means no change, never detach.
- State moves: create with optional parent; assign or remove sub-church admin; leaders reflect assignment status.

## Entity 6: User Account Control (Manage Users row)

- What it is: Row-level control set on `/settings`.
- Fields:
  - userId: target user key.
  - role: assigned role via "Assign role..." dropdown.
  - accountStatus: ACTIVE or DISABLED via Disable/Enable.
  - credentialState: current plus last reset result.
  - Direct Permissions: removed. Zero control shows in this fix.
- Relationships: acts on Portal User rows inside admin scope.
- Validation: role save checks permission and gives feedback. Disable/Enable asks for confirm and shows result. Reset Credentials rate-limits and returns non-disclosing result per constitution.
- State moves: role change saves and confirms; status flips with confirm; credential reset issues new credential without touching the admin own session.

## Uniqueness and null rules

- Email unique check applies to non-null values only. Null repeats freely.
- Phone check strips separators then counts digits. Rule: 7 to 15 digits, optional leading plus.
- Blank email string never persists. System stores null.
- Omitted optional fields on PATCH mean no change. System never clears on omit.
