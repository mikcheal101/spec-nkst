# Quickstart: Portal UX Leadership Fixes

**Feature**: specs/025-portal-ux-leadership-fixes/spec.md
**Date**: 2026-12-14
**Language**: ASD-STE100. Short sentences. Active voice.

Use this guide to prove the fix works end to end. Do not commit or push without approval from Hirekaan Micheal Hemen.

## Prerequisites

- Signed-in SUPER_ADMIN test account with valid church scope.
- Signed-in church admin test account with valid sub-church scope.
- Web portal runs locally. API runs locally with test database.
- Browsers: Chrome, Firefox, Safari, Edge. Viewports: 1920px, 768px, 375px.

## Step 1: Profile access and loaders

1. Sign in as SUPER_ADMIN. Open `/profile`.
2. Confirm: no "Access denied" banner. Form stays usable. All loaders settle.
3. Open Security tab. Confirm: same clean result.
4. Force a secondary request to 403 in test setup. Confirm: main form stays usable. No global denial.
5. Expected: SC-001 passes in 10 of 10 trials.

## Step 2: Card focus and spacing

1. Click inside each profile input and one shared card input.
2. Confirm: outer card shows no blue ring. Input keeps its own focus ring.
3. Measure gap between tab pills and "Account profile". Confirm: at or above 24px.
4. Expected: SC-002 and SC-003 pass.

## Step 3: Inline clear buttons

1. Type in Full name, Email, Phone number.
2. Confirm: zero centered Clear links below fields. One trailing clear button sits inside each input.
3. Click each clear button. Confirm: field clears. Text never overlaps the button at desktop and 375px.
4. Expected: SC-004 passes.

## Step 4: Create Church modal

1. Open Create Church modal.
2. Confirm: zero Facebook icons. Church or Building2 icon sits inline with "Church Details".
3. Open Parent Church dropdown.
4. Confirm: all options are legible (contrast at or above 4.5:1). Menu shows above Cancel/Save with no clipping at desktop and 375px.
5. Expected: SC-005 and SC-006 pass.

## Step 5: Church detail and search

1. Open `/churches/:id` (example ALAGOMEJI).
2. Confirm: back arrow, Churches, slash, and name sit on one horizontal line.
3. Type in "Search assignments...".
4. Confirm: icon sits inside the input at the left edge. No overlap.
5. Open Assign Sub-Church Administrator modal.
6. Confirm: wide dialog (about 672px desktop). Filters and table have clean space. Layout adapts at 375px.
7. Expected: SC-007, SC-008, SC-009 pass.

## Step 6: Member contact and session safety

1. Create a member with valid phone and blank email.
2. Confirm: create succeeds. Member shows in list. Email stores null.
3. Repeat for a second member without email. Confirm: no unique error.
4. Try blank phone. Confirm: validation blocks save with clear error.
5. In the Temporary password modal confirm: light high-contrast surface; 12px or larger gap between value and Copy button; no overlap at desktop and 375px.
6. Click Copy password. Click "I have saved it". Confirm: admin stays signed in. Zero logout redirect. Repeat 10 times.
7. Expected: SC-010 and SC-011 pass.

## Step 7: Tables and sidebar

1. Open table views with ACTIONS column.
2. Confirm: action buttons sit directly below the header. No drift. No clipping.
3. Open sidebar on desktop and 375px.
4. Confirm: zero Admins entry. Visit `/admins`. Confirm: redirect to a valid view.
5. Expected: SC-012 and SC-013 pass.

## Step 8: Leadership flow

1. As SUPER_ADMIN open Pastors, Elders, Deacons entry points.
2. Assign a pastor title to an existing member. Confirm: member and church views show the title.
3. Update then remove the title. Confirm: member stays. Title shows INACTIVE in history.
4. Repeat for elder and deacon. Confirm: zero dead links.
5. Expected: SC-014 passes.

## Step 9: Manage Users

1. Open `/settings` Manage Users.
2. Confirm: helper text explains role, status, and credential purpose.
3. Open "Assign role...". Select a role. Confirm: save with feedback.
4. Use Disable then Enable. Use Reset Credentials. Confirm: confirm and result states work. Spacing stays clean.
5. Confirm: zero Direct Permissions controls show.
6. Expected: SC-015 passes.

## Step 10: Governance and gates

1. Search touched screens for removed governance labels. Confirm: zero remain.
2. Run lint, type check, unit, integration, contract, and Playwright suites for touched modules.
3. Confirm: zero failures. Coverage at or above 95 percent per required layer.
4. Expected: SC-016 passes.

## References

- Spec: `specs/025-portal-ux-leadership-fixes/spec.md`
- Data model: `specs/025-portal-ux-leadership-fixes/data-model.md`
- Contracts: `specs/025-portal-ux-leadership-fixes/contracts/`
- Research: `specs/025-portal-ux-leadership-fixes/research.md`
