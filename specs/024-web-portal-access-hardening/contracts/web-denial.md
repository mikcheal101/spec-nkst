# Contract: Web Portal Denial Page

**Spec refs**: FR-002, FR-003, FR-004; SC-001.

## Web page behavior (plain member opens a protected route)

- **Display**: An inline unauthorized-access page inside the web portal.
- **Session**: The session stays active. The page does not auto-redirect.
- **Next action**: The page offers a safe next action (for example return to home or open the mobile application).

## API behavior (plain member calls a protected API)

- **Status**: `403 Forbidden` with a standard error.
- **Rule**: Zero state change. Zero data leak. Client gates never replace this server check.

## Authorized roles

- **Values**: `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with the authority flag. `CHURCH_ADMIN` is a first-class portal role verified against `ERole` and `AuthorityRoles`.
- **Rule**: A user with at least one authorized role passes the gate. A user with none sees the denial page.

## Mutual separation with mobile

- **Web portal**: The web portal admits authorized roles only. The web portal denies plain members.
- **Mobile (iOS and Android)**: The mobile application admits plain members for self-service. The mobile application denies leadership and admin roles with a standard error and zero state change.
