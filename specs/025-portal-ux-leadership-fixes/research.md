# Research: Portal UX Leadership Fixes

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md
**Date**: 2026-12-14
**Language**: ASD-STE100. Short sentences. Active voice.

## R-01: False Access-Denied on /profile for SUPER_ADMIN

- Decision: Isolate secondary section failures from the main account form. Main form renders from the account principal. Secondary member-tier or church sub-requests fail soft to neutral or not-applicable state. Only genuine auth denial on the main account path renders a denial.
- Rationale: Secondary 403/404 must not block an authorized account. Fail-closed stays for the main gate and cross-tenant checks.
- Alternatives considered: Single global error for the page (rejected: hides valid data and causes false denial); silent skip of errors (rejected: leaves stuck loaders).

## R-02: Stuck loaders on /profile

- Decision: Each loader binds to one request with settled states: loaded, empty, or not-applicable. Platform admins with no member record see not-applicable. No shared spinner blocks the form.
- Rationale: Explicit settle rules remove stuck states and keep the form usable.
- Alternatives considered: One page-level spinner (rejected: blocks interaction); infinite retry (rejected: wastes calls).

## R-03: Card outer focus ring

- Decision: Remove `focus-within` and active outline rules from shared card containers. Keep `:focus-visible` rings on inputs, buttons, links, and dropdown triggers.
- Rationale: Container rings add noise. Control rings preserve keyboard access.
- Alternatives considered: Keep container ring with softer color (rejected: still fails acceptance); remove all rings (rejected: breaks accessibility).

## R-04: Tab-to-heading spacing

- Decision: Apply minimum 24px (1.5rem) top margin on the Account profile section below the tab pill bar via theme spacing token.
- Rationale: Token keeps spacing consistent across pages and passes the measured gap check.
- Alternatives considered: Ad hoc pixel value per page (rejected: drifts over time).

## R-05: Centered Clear links vs inline clear button

- Decision: Delete centered Clear text links. Add one trailing icon button inside each input with accessible name, 36 to 44px hit target, and extra right input padding.
- Rationale: Inline button matches platform pattern, prevents text overlap, and works at 375px.
- Alternatives considered: Keep text links and add buttons (rejected: duplicates controls); no clear control (rejected: hurts usability).

## R-06: Facebook icon on Create Church modal

- Decision: Replace all Facebook icons on the modal badge and Church Details heading with Church or Building2 from lucide-react. Align icon inline with the title in a horizontal flex row.
- Rationale: Brand match. Inline row fixes stacked layout.
- Alternatives considered: Custom SVG (rejected: adds unapproved asset); text-only header (rejected: loses visual anchor).

## R-07: Parent Church dropdown legibility and layering

- Decision: Render menu on an opaque surface with dark text, clear hover and selected states, and readable empty and loading states. Layer menu above the modal footer via portal with z-index above footer and unclipped overflow.
- Rationale: Opaque surface fixes contrast. Portal fixes clipping behind Cancel/Save.
- Alternatives considered: Transparent menu with shadow only (rejected: fails contrast); inline expand inside body scroll (rejected: still clips).

## R-08: Breadcrumb stacking on /churches/:id

- Decision: Render back arrow, Churches link, separator, and church name in one inline-flex row with centered items and no wrap on the link.
- Rationale: One row fixes the vertical drop and passes the 2px center-delta check.
- Alternatives considered: Block layout with margin (rejected: keeps stacking risk).

## R-09: Search icon outside input

- Decision: Use a positioned wrapper with the icon absolutely centered at the left edge and matching left input padding.
- Rationale: Standard pattern. Icon stays inside the border at all widths.
- Alternatives considered: Icon as separate element (rejected: current defect); background image icon (rejected: harms screen readers).

## R-10: Assign Sub-Church Administrator modal size

- Decision: Widen dialog to about 672px (max-w-2xl) on desktop with responsive padding and clean filter spacing. Stack filters at 375px.
- Rationale: Width removes cramped columns without breaking mobile.
- Alternatives considered: Keep narrow dialog with horizontal scroll (rejected: fails usability); full-screen dialog (rejected: too heavy).

## R-11: Temporary password modal contrast and copy gap

- Decision: Use a light high-contrast surface with dark text and clear warning callout. Put the password in a padded row with 12 to 16px gap to the Copy button and wrap or scroll for long strings.
- Rationale: Passes contrast check and removes button overlap at 375px.
- Alternatives considered: Dark surface with light text (rejected: current defect); tight row without gap (rejected: causes overlap).

## R-12: Admin logout after member create

- Decision: Never write new member credentials into the creator session store. Copy action uses clipboard only. Close action only dismisses the modal. Creator token stays untouched.
- Rationale: Root cause is session overwrite or forced refresh on new credentials. Isolation preserves the admin session.
- Alternatives considered: Re-login after create (rejected: breaks workflow); shared credential state (rejected: unsafe).

## R-13: Phone-required, email-optional rule

- Decision: Require phone with 7 to 15 digits and optional leading plus after stripping spaces, dashes, and parentheses. Email stays optional. Backend normalizes blank or whitespace-only email to null before validation and uniqueness checks.
- Rationale: Matches clarification answers. Null normalization prevents empty-string unique collisions for members without email.
- Alternatives considered: Require both phone and email (rejected: blocks valid members); keep empty string (rejected: causes unique errors).

## R-14: ACTIONS column alignment

- Decision: Right-align header and row action group in one shared flex pattern with uniform gap and vertical centering.
- Rationale: Shared pattern removes drift and clipping at the card edge.
- Alternatives considered: Left-align both (rejected: conflicts with existing table style); per-row custom alignment (rejected: drifts).

## R-15: Dead Admins navigation

- Decision: Remove Admins entry from sidebar config and component. Redirect legacy `/admins` and `/invite-admin` routes to a valid management view.
- Rationale: Matches clarification answer. Old bookmarks keep working.
- Alternatives considered: 404 for legacy routes (rejected: breaks bookmarks); keep dead link (rejected: current defect).

## R-16: Leadership flow shape

- Decision: Assign titles to existing members only. Reuse existing pastor, elder, deacon modules and permission checks. Removal keeps the member and marks the title inactive.
- Rationale: Matches clarification answers. No new account creation. History stays auditable.
- Alternatives considered: Create new leader accounts in flow (rejected: out of scope); hard delete on removal (rejected: loses history).

## R-17: Manage Users usability

- Decision: Add helper text for role, status, and credential purpose. Fix role dropdown open and save with feedback. Fix Disable/Enable and Reset Credentials with confirm and result states. Remove Direct Permissions control from the row.
- Rationale: Matches clarification answer. Clear purpose plus working controls restores admin use.
- Alternatives considered: Keep disabled Direct Permissions with explanation (rejected: clarification chose removal); tooltip-only help (rejected: too weak).

## R-18: Governance removal and dead code cleanup

- Decision: Remove unrequested governance labels and placeholder controls from touched screens only. Delete unused symbols, imports, routes, branches, and commented blocks in touched files. Keep shared utilities and tests.
- Rationale: Scoped cleanup limits risk. Shared code stays intact.
- Alternatives considered: Repo-wide sweep (rejected: too broad for this fix); copy-only change without code cleanup (rejected: leaves debt).
