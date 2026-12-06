#!/usr/bin/env python3
"""Second pass: resolve dynamic class expressions into Tailwind utilities."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4] / "src" / "web" / "src"

FILES = [
    "shared/components/ConfirmDialog.tsx",
    "shared/components/SearchableSelect.tsx",
    "components/ChurchCombobox.tsx",
    "components/Layout.tsx",
    "pages/Settings.tsx",
    "pages/Projects.tsx",
    "pages/ChurchDetail.tsx",
    "pages/Members.tsx",
    "pages/Elders.tsx",
    "pages/Pastors.tsx",
    "pages/Deacons.tsx",
    "pages/Churches.tsx",
    "pages/Notifications.tsx",
    "pages/Profile.tsx",
    "pages/Announcements.tsx",
    "pages/Admins.tsx",
]

REPLACEMENTS = {
    "'btn-primary'": "' bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong'",
    "'btn-outline'": "' bg-transparent text-ink-secondary border-line-strong'",
    "'btn-danger'": "' bg-danger text-ink-inverse hover:bg-danger/90'",
    "' selected'": "' bg-accent/10 text-accent-strong'",
    "' active'": "' bg-accent text-on-accent'",
    "'active'": "' bg-accent text-on-accent'",
    "' is-open'": "' rotate-90'",
    "' st-page-btn--active'": "' border-accent bg-accent text-on-accent'",
    "'status-active'": "' bg-success-surface text-success'",
    "'status-inactive'": "' bg-surface-muted text-ink-muted'",
    "'badge-success'": "' bg-success-surface text-success'",
    "'badge-secondary'": "' border border-line bg-surface-muted text-ink-secondary'",
    "'badge-warning'": "' bg-warning-surface text-warning'",
    "'badge-danger'": "' bg-danger-surface text-danger'",
    "'badge-primary'": "' bg-accent/10 text-accent-strong'",
    "'unread'": "' border-accent/30 bg-accent/5'",
    "'is-active'": "' bg-accent/10 text-accent-strong'",
    "'is-inactive'": "' text-ink-muted'",
    "'mf-input-invalid'": "' border-danger focus:border-danger'",
    "'success'": "' bg-success-surface text-success'",
    "'danger'": "' bg-danger-surface text-danger'",
    "'secondary'": "' border border-line bg-surface-muted text-ink-secondary'",
    "'priority'": "' bg-warning-surface text-warning'",
}

for rel in FILES:
    path = ROOT / rel
    text = path.read_text(encoding="utf-8")

    # Ensure a space before every ${...} inside className template literals.
    text = re.sub(
        r'className=\{`([^`]*)`\}',
        lambda m: 'className={`' + re.sub(r'(?<! )\$\{', ' ${', m.group(1)) + '`}',
        text,
    )

    for old, new in REPLACEMENTS.items():
        text = text.replace(old, new)

    path.write_text(text, encoding="utf-8")
    print("patched", rel)
