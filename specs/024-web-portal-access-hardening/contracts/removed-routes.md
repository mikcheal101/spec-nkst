# Contract: Removed Admins and Invite-Admin Routes

**Spec refs**: FR-008, FR-009, FR-010; SC-004.

## Removed surfaces

- Standalone admins page route and navigation links: deleted.
- Invite-admin UI controls and client service calls: deleted.
- Server endpoints and handlers with no other use: deleted.

## Old-call behavior

- **Web**: A removed route shows a standard not-found page with a valid next action.
- **API**: A call to a removed endpoint receives a standard not-found response with zero side effects.

## Preserved behavior

- Church and sub-church administration through existing authorized roles keeps working. Existing tests for church administrator assignment stay green.
