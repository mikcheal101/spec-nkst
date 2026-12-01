# Feature Specification: Church Creation Confirmation and Live Search/Counter Sync

**Feature Directory**: `specs/010-church-search-live-sync`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: "Covering: (1) registering a church shows a clear creation confirmation/alert and immediately surfaces the new church in the churches list and church search bar; (2) the top-of-page search bar filters/executes search with visible results instead of having no effect; (3) dashboard counters reflect live state and stay synced after mutations instead of having no effect. Include acceptance criteria and edge cases."

## Clarifications

### Session 2026-11-30

- Q: Which record types must the top-of-page search cover? → A: All record types in the supported search corpus that the user is authorized to see.
- Q: How should the top-of-page search present its results? → A: Live grouped suggestions while typing; Enter opens a dedicated full results page.
- Q: When a church is created while the churches list has an active search, filter, sort, or non-default page, what should happen? → A: Clear search/filter/sort, return to page 1, and highlight the new church.
- Q: What should trigger dashboard counter updates? → A: Successful in-app mutations plus dashboard navigation/refocus; no periodic background polling.
- Q: How should the church creation confirmation be presented? → A: Auto-dismissing success toast naming the church, announced to assistive technology, plus a persistent list highlight.
- Q: When does the persistent created-church highlight end? → A: It persists for the current churches-list session or until the user navigates away or changes the search, filter, sort, or page; it MUST NOT be cleared by a timer.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Register a Church With Confirmation and Immediate Visibility (Priority: P1)

As an authorized church administrator, I want a clear confirmation after I register a church and to see that church appear immediately in the churches list and church search, so that I know the registration succeeded and can start working with the new church right away.

**Why this priority**: Registration is the primary create workflow. Without trustworthy confirmation and immediate visibility, users retry submissions, create duplicates, or assume the system failed. This is the highest-value correction.

**Independent Test**: Can be fully tested by registering a valid church and verifying a confirmation naming the church appears, the church is present in the churches list without a manual refresh, the new card is visible, highlighted, and scrolled into view, the highlight persists until navigation or a search/filter change, and the same church is returned when searched by its name or address.

**Acceptance Scenarios**:

1. **Given** an authorized user on the churches page, **When** they submit a valid new church, **Then** the system shows an auto-dismissing success toast naming the created church, announces it to assistive technology, highlights the church in the list for the current list session, and closes or resets the form.
2. **Given** a church was just registered successfully, **When** the user views the churches list without manually refreshing, **Then** the new church is rendered on page 1, scrolled into view, and highlighted with its correct name, address, and hierarchy details.
3. **Given** a church was just registered successfully, **When** the user searches the churches list by the new church's name or address, **Then** the new church is returned in the search results.
4. **Given** the churches list is filtered, sorted, or on a later page when a church is registered, **When** creation succeeds, **Then** the system clears the search, filter, and sort, returns to page 1, and persistently highlights the new church without a manual refresh.
5. **Given** a registration request fails validation, authorization, or an unexpected error, **When** the user submits it, **Then** the system shows an actionable error, does not show a success confirmation, and keeps the entered data available for correction.
6. **Given** the user submits the same registration twice through repeated clicks or retries, **When** the request is processed, **Then** the system prevents a duplicate submission and reports a single truthful outcome.

---

### User Story 2 - Use the Top-of-Page Search Bar to Get Visible Results (Priority: P1)

As an authenticated user, I want the top-of-page search bar to accept my query and show visible, relevant results, so that I can quickly find churches and other records I am allowed to see instead of typing into a control that appears to do nothing.

**Why this priority**: A search control that silently does nothing is a broken primary navigation affordance. It blocks discovery of churches and other records and erodes trust in the whole application.

**Independent Test**: Can be fully tested by typing a query into the top-of-page search bar, pressing Enter, and verifying results appear for matching records, a clear no-results state appears for non-matching queries, and selecting a result navigates to it.

**Acceptance Scenarios**:

1. **Given** an authenticated user on any main page, **When** they type a non-empty query into the top-of-page search bar, **Then** the interface shows live grouped suggestions containing matching records.
2. **Given** the user has typed a query, **When** they submit it with Enter, **Then** a dedicated full results page opens with the matching records for that query.
3. **Given** matching records exist, **When** results are shown, **Then** each result displays enough identifying information (for example record type, name, and location or parent context) to distinguish it, and selecting it navigates to that record.
4. **Given** no records match the query, **When** the search runs, **Then** the user sees an explicit "no results" message for that query rather than an unchanged page.
5. **Given** the user clears the query or submits an empty/whitespace-only query, **When** the search input changes, **Then** the search returns to its default state or shows guidance, and never silently leaves stale results on screen.
6. **Given** the search is running, **When** results are not yet available, **Then** a loading indication is visible, and if the search fails, an actionable error with a retry option is shown.
7. **Given** the query contains leading/trailing spaces, mixed case, punctuation, or non-Latin characters, **When** the search runs, **Then** the system normalizes the query safely and returns matching results or a clear no-results state without error.

---

### User Story 3 - Trust Dashboard Counters and Keep Them Synced After Changes (Priority: P2)

As an authenticated user, I want dashboard counters to reflect the current state of the system and to update after I create, edit, or delete records, so that the dashboard is a reliable snapshot I can act on.

**Why this priority**: Counters that never change and cannot be refreshed mislead users about church activity and data completeness. This builds on the create and search fixes but is independently valuable.

**Independent Test**: Can be fully tested by loading the dashboard, recording counter values, creating/editing/deleting a church or other counted record, and verifying the affected counters update without a manual page reload; then reloading and verifying the values match the authoritative state.

**Acceptance Scenarios**:

1. **Given** an authenticated user opens the dashboard, **When** counter data is available, **Then** each counter displays the current value for its measure (members, contributions, churches, projects, announcements) rather than a hardcoded or stale value.
2. **Given** the dashboard is open, **When** the user creates, updates, or deletes a counted record (for example a church), **Then** the affected counters update automatically without a manual page reload.
3. **Given** the user completes a mutation, **When** they navigate away and return to the dashboard, **Then** the counters show the updated values.
4. **Given** the user reloads the dashboard after a mutation, **When** the counters load, **Then** their values match the authoritative current state.
5. **Given** counter data is still loading, **When** the dashboard is displayed, **Then** placeholders/loading indicators are shown instead of misleading zero values.
6. **Given** counter data cannot be loaded, **When** the dashboard is displayed, **Then** an actionable error or unavailable state is shown instead of presenting stale zeros as real values.
7. **Given** a mutation fails, **When** the user remains on the dashboard, **Then** counters do not change and no false success is shown.

---

### Edge Cases

- A church is created while the churches list has an active search filter that does not match the new church's name or address. The system MUST clear the search/filter/sort, return to page 1, and persistently highlight the new church so it is visibly confirmed rather than silently hidden.
- A church is created while the user is on a later results page or a non-default sort order. The system MUST return the list to page 1 under cleared view constraints and persistently highlight the new church, without requiring a manual refresh.
- A church is created while page-1 data is still cached through placeholder data. The system MUST insert the created church into the page-1 result set or await the refetch before scrolling/highlighting, so the new card is visible and the highlight is not applied to a missing element.
- The server successfully persists a church but the response is lost (network interruption). The system MUST avoid a duplicate church on retry and MUST reconcile to the persisted state on refresh; the user MUST NOT be told creation failed if it actually succeeded.
- A user double-clicks submit or retries while the first request is still in progress. The system MUST accept at most one church creation and show one truthful confirmation.
- Duplicate or conflicting church identity (same parent, or both root, plus the same case-insensitive trimmed name) is submitted, including with a different address. The system MUST reject it with one clear conflict message and MUST NOT add a duplicate entry to the list, search, or counters.
- The top-of-page search query is empty, whitespace-only, extremely long, or contains characters with special/script meaning. The system MUST handle it safely with no crash, no injection, and no silent no-op.
- The top-of-page search is used while results span multiple entity types or multiple pages. The system MUST present results in a comprehensible, navigable way and MUST indicate when more results exist.
- A search result refers to a record the user is no longer permitted to view, or that was deleted after results loaded. Selecting it MUST show a clear not-found/unauthorized state rather than a broken page or leaked data.
- Search results MUST respect the user's current permissions and organization scope; a user MUST NOT discover records they are not allowed to see through search.
- The user changes role/permissions or signs out in another tab while searching or viewing counters. The next search or dashboard load MUST apply current authorization and not display protected data.
- The dashboard is opened with zero records. Counters MUST display zero legitimately, clearly distinct from a loading or unavailable state.
- Counter values are large or fractional (for example monetary contributions). They MUST be formatted consistently and MUST NOT be truncated or rounded in a misleading way.
- Another user changes data concurrently while the dashboard is open. The dashboard MUST reflect the latest state on refresh/navigation and MUST NOT present an outdated value as permanent.
- Multiple rapid mutations occur in sequence. The dashboard MUST settle on the final correct values, not an intermediate or out-of-order result.
- The churches list, the churches-list search, and the dashboard are viewed across browser tabs or sessions. A successful mutation in one context MUST become visible when the other context next refreshes or refocuses.
- A newly registered sub-church is created under a parent church. It MUST appear in the churches list/search under the correct parent context and MUST be reflected in the churches counter.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST show a clear, user-visible success confirmation after a church is successfully registered. The confirmation MUST be an auto-dismissing toast that names the created church, MUST be announced to assistive technology, and MUST be accompanied by a persistent highlight of the new church in the churches list. The highlight MUST persist for the current churches-list session or until the user navigates away or changes the search, filter, sort, or page; it MUST NOT be cleared by a timer.
- **FR-002**: The system MUST close or reset the registration form after a successful registration so the user cannot accidentally resubmit the same church.
- **FR-003**: The system MUST surface a newly registered church in the churches list without requiring a manual page refresh. It MUST insert the created church into the page-1 result set immediately or await the refetch before scrolling/highlighting, so cached placeholder data cannot hide the new card or block the highlight.
- **FR-004**: The system MUST make a newly registered church discoverable through the churches search by its name and address within the 2-second window defined by SC-002 after creation.
- **FR-005**: When the churches list is filtered, sorted, or paginated in a way that would hide a newly registered church, the system MUST clear the search, filter, and sort, return to page 1, and visibly and persistently highlight the new church.
- **FR-006**: The system MUST prevent duplicate church creation caused by repeated submissions or retries. A duplicate or conflicting church identity MUST be rejected with a clear conflict message and no duplicate record, list entry, search entry, or counter change. When a create response is lost or ambiguous (network interruption, timeout, or aborted response), the client MUST reconcile by re-reading the scoped page-1/churches-search state before reporting failure or allowing a blind retry, so an already-persisted church is reported once as success rather than as a failure or a second record.
- **FR-007**: On failed church registration (validation, authorization, conflict, or unexpected error), the system MUST show an actionable error, MUST NOT show a success confirmation, and MUST preserve the user's entered data for correction.
- **FR-008**: The system MUST provide a top-of-page search bar that searches every record type in the supported search corpus that the current user is authorized to see and produces a visible response to user queries, including live grouped suggestions while the user types, and MUST never behave as a silent no-op.
- **FR-009**: The system MUST execute the top-of-page search when the user submits a query (for example by pressing Enter) and MUST open a dedicated full results page displaying the matching records for that query.
- **FR-010**: Each search result MUST display sufficient identifying information (record type plus distinguishing name and context) and MUST allow the user to open the underlying record.
- **FR-011**: The system MUST show an explicit no-results state when a query has no matches, and MUST show loading and error/retry states while a search is pending or has failed.
- **FR-012**: The system MUST treat empty or whitespace-only search input as a reset/default state, and MUST safely normalize surrounding whitespace, letter case, punctuation, and Unicode input without errors.
- **FR-013**: The system MUST restrict search results to records the current user is authorized to view, based on current role, permission, and organization scope.
- **FR-014**: The system MUST display dashboard counter values from the current authoritative data source for members, contributions, churches, projects, and announcements where an authoritative source is available, and MUST show an explicit unavailable state for any counter whose authoritative source is not configured or cannot be reached.
- **FR-015**: The system MUST refresh affected dashboard counters after a successful in-app mutation (create, update, or delete) without requiring a manual page reload, and MUST revalidate them whenever the dashboard is navigated to or the window regains focus. Periodic background polling is not required.
- **FR-016**: The system MUST keep dashboard counters consistent when the user navigates away and back, reloads the page, returns to a previously opened tab, or refocuses the dashboard window.
- **FR-017**: The system MUST show loading/placeholder states while counter data is loading and an actionable unavailable/error state when counter data cannot be loaded, and MUST NOT present stale or placeholder zeros as real values.
- **FR-018**: A failed mutation MUST NOT change dashboard counters and MUST NOT produce a success confirmation.
- **FR-019**: The system MUST prevent duplicate mutations from repeated clicks or retries and MUST report a single truthful outcome.
- **FR-020**: The system MUST make the search input and results usable by keyboard and assistive technology, including a programmatic label for the search input, focusable results, and announcements of search status and new confirmations.
- **FR-021**: The system MUST include automated verification for the behaviors in this specification across unit, integration, and end-to-end layers, covering happy paths, permission filtering, validation/conflict failures, empty states, and the edge cases listed above.

### Key Entities *(include if feature involves data)*

- **Church**: A registered church record with a name, address, optional parent church, and hierarchy relationships. Newly created churches become visible in lists, search, and church counts.
- **Church Registration Confirmation**: The user-visible outcome of a church creation attempt, delivered as an auto-dismissing toast naming the created church plus a persistent list highlight that lasts for the current list session or until navigation/filter change, or as an actionable failure reason with no success indication.
- **Search Query and Result**: A user-entered query and the permission-filtered set of matching records returned across supported record types, including record type, display name, contextual details, and a navigation target.
- **Dashboard Counter**: A displayed aggregate for members, contributions, churches, projects, or announcements, derived from current data and refreshed after relevant mutations.
- **User Session and Permissions**: The authenticated user's identity, role, permissions, and organization scope that determine which records are visible in lists, search, and counters.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of successful church registrations in testing display a confirmation identifying the created church within 1 second of the successful response.
- **SC-002**: 100% of newly registered churches in testing appear in the churches list, are visible on page 1, are scrolled into view, are highlighted, and are returned by a churches search on their name or address within 2 seconds, without a manual refresh.
- **SC-003**: At least 95% of top-of-page search queries in testing produce a visible result set or explicit no-results state within 2 seconds, with zero silent no-ops.
- **SC-004**: 100% of tested successful mutations update the affected dashboard counters within 1 second without a manual page reload, even when announcement and optional provider counters are fetched in parallel under a 250 ms per-provider budget.
- **SC-005**: 100% of tested dashboard reload/navigation checks show counter values matching the authoritative current state.
- **SC-006**: 100% of tested failures (validation, conflict, authorization, network, server) show an actionable message and leave no false success confirmation, duplicate record, or changed counter.
- **SC-007**: At least 90% of users completing a moderated usability check register a church and find it through search on their first attempt without retrying out of uncertainty.
- **SC-008**: At least 95% of the acceptance scenarios and edge cases in this specification are covered by traceable automated tests before release.

## Assumptions

- The system already supports church registration, a churches list, a churches search, a top-of-page search control, and a dashboard with counters; this feature corrects their feedback, activation, and synchronization behavior rather than introducing a new church domain.
- Scope is the web application. Mobile or other client surfaces are out of scope unless they already consume the same behaviors.
- "Immediately" means without a manual page refresh: typically within 2 seconds for list/search visibility and within 1 second for dashboard counter updates on a normal network connection.
- The top-of-page search covers all discoverable record types in the supported search corpus that the user is permitted to see, presented as grouped suggestions and/or a results view. The initial corpus is churches and members/people with role facets (pastors, elders, deacons, administrators); the result-type registry is extensible to announcements, contributions, and projects when their owning services publish index changes.
- Search behavior is case-insensitive and includes partial matches on display name and relevant location/context fields; exact ranking is not mandated.
- Dashboard counters are derived from authoritative current data; real-time push updates and periodic background polling are not required, but automatic refresh after successful mutations and revalidation on dashboard navigation or window refocus are required.
- Dashboard counters in scope are members, contributions, churches, projects, and announcements, matching the dashboard already present.
- Duplicate church identity follows the existing parent-scoped, case-insensitive, trimmed-name rule: two active churches conflict when they share the same parent (or are both root) and the same `LOWER(TRIM(name))`, enforced by `ChurchServiceImpl.createChurch`/`updateChurch` through `ChurchRepository.existsDuplicateNameInParent`/`existsDuplicateNameInParentExcludingId` and the `uk_church_parent_normalized_name` database constraint; address, email, and phone are not part of identity. This specification requires truthful conflict feedback and no duplicate side effects, not a new duplicate definition.
- Users are authenticated and authorized before reaching these surfaces, and existing role/permission and organization-scope rules apply.

## Dependencies

- Existing church registration, churches list, churches search, and dashboard surfaces.
- Existing authentication, role/permission, and organization-scope enforcement.
- Existing authoritative data and aggregate sources for dashboard counters.
- Existing notification/feedback patterns for success and error messages.
- Existing automated test infrastructure for web unit, integration, and end-to-end verification.

## Scope Boundaries

### In Scope

- Success confirmation and form reset after church registration.
- Immediate visibility of a newly registered church in the churches list and churches search.
- Correct handling of active filters, sort, and pagination after church creation.
- A functioning top-of-page search that shows suggestions/results, no-results, loading, and error states.
- A derived, rebuildable search index kept synchronized from the authoritative data source, including degraded-mode fallback and an administrative rebuild capability.
- Permission-aware search results and navigation to selected results.
- Dashboard counters that load current values and stay synchronized after successful mutations.
- Truthful failure behavior, duplicate-submission prevention, and accessibility for the above surfaces.
- Automated test coverage for in-scope behavior.

### Out of Scope

- Adding new church attributes, hierarchy rules, or duplicate-identity definitions.
- Redesigning the churches list, dashboard, or navigation beyond the changes needed for confirmation, search activation, and synchronization.
- Real-time push-style live updates; refresh/revalidation on mutation and navigation is sufficient.
- Advanced relevance tuning, learning-to-rank, or custom ranking models beyond deterministic prefix, exact, and bounded-fuzzy matching.
- Indexing record types whose owning service does not publish change events in this release; the result-type registry is extensible but contributions, projects, and announcements are not part of the search corpus in v1.
- Mobile-native implementations of the same surfaces.
- Bulk import, migration, or data-repair of previously created records beyond the administrative full-reindex command needed to build the derived search index.
