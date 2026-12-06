# App.css Ownership Map

**Source**: `src/web/src/App.css` at `HEAD` — 3,005 lines, 58 section comments, 388 unique class selectors.
**Rule**: each section is deleted by the task that converts its owning surface. T022 is the single
approved exception (shared primitives consumed by every surface). T078 removes the file after the
last conversion.

| Section | Lines | Selectors | Owner task | Sample classes |
|---|---:|---:|---|---|
| Loading | 1–6 | 1 | T022 / T101 | `loading-screen` |
| Auth Pages | 7–84 | 11 | T032 | `auth-card,auth-cross,auth-description,auth-footer-text,auth-form` |
| Form Elements | 85–103 | 2 | T022 | `form-group,required` |
| Buttons | 104–190 | 5 | T022 | `btn,btn-create,btn-primary,disabled,spinner` |
| Skeleton | 191–244 | 8 | T022 | `btn-add-icon,btn-full,btn-outline,btn-sm,skeleton` |
| Alerts | 245–249 | 3 | T022 | `alert,alert-error,alert-success` |
| Tiv-Patterned Layout | 250–414 | 26 | T041 | `active,header-avatar,header-badge,header-btn,header-left` |
| Dashboard | 415–497 | 21 | T093 / T065 | `amber,blue,card,dashboard-cards,down` |
| Chart | 498–506 | 7 | T065 | `chart-bar-fill,chart-bar-group,chart-bar-label,chart-bar-track,chart-bar-value` |
| Dashboard Church Tree | 507–516 | 7 | T065 | `church-tree-dashboard,dash-church-admin,dash-church-header,dash-church-name,dash-church-row` |
| Page Layout | 517–522 | 1 | T041 | `page-header` |
| Dialog / Modal | 523–547 | 5 | T022 | `dialog,dialog-actions,dialog-form,dialog-lg,dialog-overlay` |
| Announcement Modal | 548–631 | 26 | T065 | `active,announcement-dialog,btn,cell-truncate,close-btn` |
| Church Detail Modal | 632–683 | 4 | T049 | `church-detail-badge,church-detail-header,church-detail-modal,close-btn` |
| Pagination Right | 684–688 | 1 | T055 | `pagination-right` |
| Responsive Table | 689–699 | 1 | T048-T052 | `table-responsive` |
| Mobile Responsive | 700–903 | 30 | T039 | `btn,btn-create,church-detail-footer,crud-avatar-sm,crud-search` |
| Table | 904–930 | 4 | T055 | `clickable,data-table,data-table-wrapper,table-actions` |
| Members: Pill Tabs | 931–981 | 4 | T055 | `active,member-tab,member-tab-count,member-tabs` |
| Checkbox Label | 982–997 | 1 | T055 | `checkbox-label` |
| Pagination | 998–1039 | 8 | T055 | `btn,btn-primary,empty-state,pagination,pagination-ellipsis` |
| Church Tree | 1040–1056 | 16 | T048 | `btn-tree-spacer,btn-tree-toggle,cell-address,cell-contact,cell-level` |
| Church Detail Panel | 1057–1066 | 6 | T049 | `child-admin,child-name,church-detail,church-detail-child,church-detail-children` |
| Member Form Dialog | 1067–1261 | 31 | T046 | `full,mf-body,mf-btn,mf-btn-cancel,mf-btn-save` |
| SweetAlert2 Theme | 1262–1318 | 10 | T022 | `swal-btn,swal-btn-cancel,swal-btn-confirm,swal-btn-danger,swal-footer` |
| Settings | 1319–1321 | 1 | T070 | `page-settings` |
| Settings Tabs | 1322–1345 | 4 | T070 | `is-active,settings-tab,settings-tabs,tab-content` |
| Panel Header | 1346–1355 | 3 | T070 | `settings-panel-desc,settings-panel-header,text-center` |
| Role Cards | 1356–1370 | 6 | T070 | `settings-card,settings-card-actions,settings-card-desc,settings-card-head,settings-card-name` |
| Icon Buttons | 1371–1402 | 2 | T070 | `btn-icon,btn-icon-danger` |
| Icon Button Group | 1403–1420 | 2 | T070 | `btn-icon,btn-icon-group` |
| Role Permission Grid (grouped by action) | 1421–1444 | 5 | T070 | `role-perm-col,role-perm-col-body,role-perm-col-head,role-perm-grid,role-perm-item` |
| Permission Table (edit page) | 1445–1492 | 8 | T070 | `perm-cell-toggle,perm-cell-track,perm-scroll,perm-table,perm-table-wrap` |
| Users Table | 1493–1521 | 4 | T070 | `settings-table,settings-table-wrap,settings-td-actions,settings-th-actions` |
| User Cell | 1522–1533 | 2 | T070 | `settings-user-avatar,settings-user-cell` |
| User Status | 1534–1543 | 3 | T070 | `is-active,is-inactive,settings-status` |
| Config Form | 1544–1567 | 4 | T070 | `form-group,settings-config-bar,settings-config-form,settings-config-hint` |
| Role Edit Page | 1568–1608 | 7 | T070 | `form-group,settings-card-locked,settings-edit-bar,settings-edit-fields,settings-edit-form` |
| Shared Tabs (used outside settings) | 1609–1630 | 3 | T070 | `active,tab,tabs` |
| Shared Badges (used outside settings) | 1631–1641 | 4 | T070 | `badge,badge-priority,badge-secondary,badge-success` |
| Language Selector Button (header) | 1642–1666 | 4 | T037 | `lang-chevron,lang-code,lang-icon,lang-select-btn` |
| Language Switcher (auth pages) | 1667–1703 | 4 | T040 | `lang-chevron,lang-code,lang-icon,language-switcher` |
| Hamburger | 1704–1714 | 1 | T039 | `hamburger` |
| Sidebar Overlay | 1715–1719 | 1 | T039 | `sidebar-overlay` |
| Responsive | 1720–1866 | 30 | T039 | `dashboard-cards,form-row,hamburger,header-left,header-right` |
| Toast | 1867–1915 | 7 | T020 | `go1091292783,go1619310562,go2072408551,go3958317564,toast` |
| Church Detail Page | 1916–2157 | 30 | T049 | `cd-breadcrumb,cd-breadcrumb-current,cd-breadcrumb-link,cd-breadcrumb-sep,cd-card` |
| Church Detail: Add Button in Card Header | 2158–2181 | 1 | T049 | `cd-add-btn` |
| Searchable Table: Action Buttons | 2182–2212 | 4 | T050 | `st-actions-td,st-actions-th,table-action-btn,table-actions` |
| Assign Person Modal List | 2213–2251 | 5 | T050 | `assign-list,assign-row,assign-row-detail,assign-row-info,assign-row-name` |
| Assign Person Modal: Filter Form | 2252–2451 | 22 | T050 | `assign-filters,assign-filters-row,assign-hint,assign-results-table,assign-results-wrapper` |
| CRUD Table | 2452–2623 | 13 | T046 | `crud-avatar-sm,crud-count,crud-empty,crud-gender,crud-name-cell` |
| Table Actions | 2624–2650 | 2 | T050 | `table-action-btn,table-actions` |
| Premium Table | 2651–2812 | 15 | T046 | `church-cell,gender-cell,person-avatar,person-cell,person-email` |
| Filter Tabs | 2813–2849 | 3 | T046 | `active,filter-tab,filter-tabs` |
| Toolbar | 2850–2940 | 4 | T046 | `search-clear,search-field,sort-btn,toolbar` |
| Page subtitle count | 2941–2946 | 1 | T041 | `subtitle-count` |
| Pagination refinements | 2947–3005 | 7 | T055 | `btn,btn-outline,btn-primary,mf-dialog,mf-overlay` |

## Totals

- Sections: **58**
- Lines: **3005**
- Unique class selectors: **388** (the analysis snapshot counted 343 non-hook classes; the
  larger figure includes state/pseudo/combined selectors such as `is-active` and
  `mf-dialog` on the same rule)
- Unexplained classes: **0** — every section maps to a conversion task or the final file removal (T078).

## T080 verification (2026-12-05)

`src/web/src/App.css` no longer exists. A grep over non-test sources confirms:

- removed styling-only selectors (`page-settings`, `role-perm-grid`, `role-perm-col`,
  `btn-icon-group`, `tab-content`, `badge-priority`, `hamburger`, `lang-select-btn`,
  `toolbar`, `filter-tab`, `member-tabs`, `dashboard-cards`) have **zero** remaining usages;
- every retained hook from `contracts/test-hooks.md` (and the E2E-only `.page`,
  `.page-header`, `.page-title`, `.global-search`, `.stats-row`, `.sidebar-*` markers) is
  present on its converted element;
- the only `App.css` string matches in the tree are inside the deterministic removal gate
  (`src/styles/legacy-removal.test.ts`), which asserts the file cannot come back.

## Notes

- `Chart` selectors are dead (no live consumer); removed with T065, not restyled.
- `Dashboard` selectors are replaced by T093 KPI cards; T065 no longer owns the block.
- `Announcement Modal` is owned by T065 (US4), not T055 (US3), per analysis finding I1.
- Hook classes named in `contracts/test-hooks.md` are intentionally retained as unstyled markers
  on the converted elements; they are not legacy styling dependencies.
