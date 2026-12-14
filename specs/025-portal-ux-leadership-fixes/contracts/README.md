# Contracts: Portal UX Leadership Fixes

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md
**Date**: 2026-12-14
**Language**: ASD-STE100.

This folder holds UI and API contracts for the fix. No full code. No migrations. Field rules only.

> Contract honesty note: these YAML files are behavior notes, not executable
> OpenAPI. Do not code-generate from them. Only `manage-users.openapi.yaml`
> carries verified real routes and methods (auth-service
> `UserGovernanceController` under `/api/v1/users/...`). The member-contact and
> leadership-assignment files use illustrative paths: no `/api/v1` prefix, and
> leadership uses `/leadership-assignments` instead of the real
> `/api/v1/pastors`, `/api/v1/elders`, and `/api/v1/deacons` routes.

## C-01: Member contact contract

See `contracts/member-contact.openapi.yaml`. It defines:

- POST and PATCH accept valid phone with empty, omitted, or null email.
- Blank or whitespace-only email becomes null before validation.
- Phone rule: 7 to 15 digits, optional leading plus, after strip of spaces, dashes, parentheses.
- Missing or bad phone returns 422 with field error and zero side effects.
- Cross-tenant churchId returns 403 with exact error and zero side effects.

## C-02: Leadership assignment contract

See `contracts/leadership-assignment.openapi.yaml`. It defines:

- Assign title to existing member only. No member creation in this call.
- Removal marks title INACTIVE and keeps the member.
- Assign and remove require independent authority. Self-assignment fails with 403.
- Member and church views reflect ACTIVE titles only. History keeps INACTIVE rows.

## C-03: Manage Users contract

See `contracts/manage-users.openapi.yaml`. It defines:

- Role assign via dropdown with confirm and result feedback.
- Disable and Enable with confirm and result feedback.
- Reset Credentials with rate limit and non-disclosing result.
- Direct Permissions control is absent from rows in this fix.
- All calls run server-side scope checks and fail closed.

## C-04: Portal layout contract (UI)

- Profile: no outer card focus ring; 24px gap below tab pills; inline trailing clear buttons; no centered Clear links.
- Create Church modal: Church or Building2 icon inline with title; zero Facebook icons; opaque Parent Church menu above footer.
- ChurchDetail: one-line breadcrumb row; search icon inside input; wide assign modal at about 672px desktop.
- Temporary password modal: light high-contrast surface; 12 to 16px gap between value and Copy button; copy and close preserve admin session.
- Tables: right-aligned ACTIONS header and action group.
- Sidebar: zero Admins entry; legacy admin routes redirect to a valid view.
- Viewports: desktop and 375px. Zero horizontal overflow. Contrast at or above 4.5:1.
