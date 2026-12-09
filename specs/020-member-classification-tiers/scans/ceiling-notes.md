# File-Ceiling Notes — T088 (020-member-classification-tiers)

Measured on branch `020-member-classification-tiers` at T088 time.

## Split by this task (all now <= 200 lines)

| File | Before | After | Extraction |
| ---- | ------ | ----- | ---------- |
| `member/domain/model/Member.java` | 207 | 170 | Canonicalizers moved to `MemberContactCanonicalizer` (same package); thin delegators kept |
| `member/infrastructure/messaging/outbox/MemberEventOutbox.java` | 210 | 177 | Claimed-row dispatch moved to `MemberEventOutboxDispatchSupport` (same package) |
| `shared/exception/handler/GlobalExceptionHandler.java` | 218 | 183 | `build`/`containsAny`/`conflictDetails` bodies moved to `GlobalExceptionHandlerSupport` (same package); thin delegators kept |

All three splits are pure extractions: zero behavior change, all call sites compiling.

## Pre-existing monoliths — NOT touched (regression risk)

| File | Lines | Recommendation |
| ---- | ----- | -------------- |
| `member/application/service/MemberServiceImpl.java` | 866 | **Split** (follow-up task): coherent groups are provisioning, draft/submit flows, tier transitions, directory/search, and canonical-contact pre-checks — each maps to a `*Support` collaborator or a focused service behind the existing class as facade. Risk if rushed: deep `@Transactional` boundaries, outbox `cancel`/`dispatch` ordering, and canonical uniqueness pre-checks are easy to break; needs the full `MemberServiceImpl*Test` batch green per extracted group. |
| `member/domain/repository/MemberRepository.java` | 368 | **Exception or interface-segregation split** (follow-up decision): if it is mostly query-method declarations, the cheapest compliant shape is splitting by query family into fine-grained repository interfaces (e.g. `MemberLookupRepository`, `MemberDirectoryRepository`) sharing the same table — no behavior surface to regress. If it carries default methods with logic, extract those into a `*Support` class instead. Recommend owner confirms which shape applies before scheduling. |

Rationale for deferring: both files sit on hot paths (provisioning transactions,
tier-version optimistic locking, directory queries). Splitting them in the same
pass as the ceiling sweep multiplies regression surface; the three small files
above carried no such risk.

## T088 close-out (2026-12-08) — web split done, backend exception recorded

Decision by Hirekaan Micheal Hemen: split web, exception backend.

| File | Before | After | Extraction |
| ---- | ------ | ----- | ---------- |
| `src/web/src/pages/Announcements.tsx` | 240 | 185 | Tier notice to `AnnouncementsTierNotice.tsx` (24), toolbar to `AnnouncementsToolbar.tsx` (37), header to `AnnouncementsHeader.tsx` (23), dialogs host to `AnnouncementsDialogsHost.tsx` (51). Zero logic change, testIDs/roles/aria-labels byte-identical. `tsc --noEmit` clean, vitest `Announcements` 38/38 pass. |

Time-bound exception (backend monoliths): `MemberServiceImpl.java` (866) and
`MemberRepository.java` (368) remain over ceiling. Behavior stays frozen, no
logic change in this pass. Follow-up splits stay scheduled per the table above.
Exception expiry: next platform hardening window or before any further edits to
either file, whichever comes first. All other ceilings hold: no remaining
violation is unrecorded.
