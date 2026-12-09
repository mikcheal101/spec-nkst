# Contract: Announcement Read Filter

This contract defines the announcement read filter. The backend applies this contract on every announcement read. Web and mobile display only the items this contract returns. No client widens the result set.

## Audience values

Each announcement carries one audience value:

- `all` means general content for every tier in the church.
- `targeted` means group content for eligible members only.
- `communicant-only` means restricted content for `Verified Communicant` only.

## Visibility rules

The system grants visibility as follows:

- `Guest` sees only audience `all` in the assigned church.
- A suspended member sees only audience `all` in the assigned church. Suspension equals Guest-level access.
- `Standard Member` sees audience `all` plus eligible `targeted` items. The member never sees `communicant-only` items.
- `Verified Communicant` sees `all`, eligible `targeted`, and `communicant-only` items in the assigned church.

Eligibility for `targeted` items comes only from the per-item eligibility flag. Authorized church staff of the same church set the flag. Tier alone never grants eligibility.

## Filter order

The system applies filters in this order on every read:

1. The system derives church scope from verified server-side principal claims. The system never honors a stale token tier. The system re-checks the current tier from authoritative server-side data on each request.
2. The system filters by church ID in the database query. The system never filters scope in memory after paging.
3. The system filters by audience against the current tier.
4. The system evaluates the per-item eligibility flag for `targeted` items.
5. The system paginates the filtered result.

## Paged response shape

List reads return a Spring `Page` with scoped totals. Totals reflect the filtered church-scoped set, never the global set:

```json
{
  "content": [
    { "id": 12, "title": "Sunday service", "content": "...", "priority": "NORMAL", "expiresAt": "2026-12-14T09:00:00" }
  ],
  "totalElements": 4,
  "totalPages": 2,
  "number": 0,
  "size": 2
}
```

Single-item reads return one item or the identical-denial `403 Forbidden` from `guard-errors.md`. A denied ID and a nonexistent ID produce the identical response. Totals and pages never disclose items outside the church or above the tier.
