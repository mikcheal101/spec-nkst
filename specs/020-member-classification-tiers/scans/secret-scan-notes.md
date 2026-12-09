# Secret Scan Notes — 020 Member Classification Tiers

**Date:** 2026-12-08. **Tool:** gitleaks 8.30.1 (`/usr/local/bin/gitleaks`).
**Raw output retained:** `scans/secret-scan.txt` (console) and
`scans/secret-scan.json` (JSON report, `[]` — no leaks).

## Command (T084)

```sh
gitleaks detect --source . --no-git --report-format json \
  --report-path specs/020-member-classification-tiers/scans/secret-scan.json -v
gitleaks detect --source . --no-git -v \
  > specs/020-member-classification-tiers/scans/secret-scan.txt
```

**Result:** `no leaks found` (exit 0). Scope covered properties, YAML, compose
files, and scripts across the repository (`~15.82 MB` scanned).

## Fallback rg sweep (same pass, exit 0 with no secret-shaped hits)

Private-key and token patterns (no matches):

```sh
rg -n --no-heading -i 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY|aws_secret_access_key|ghp_[A-Za-z0-9]{20,}|xox[bap]-|-----BEGIN' \
  --glob '!node_modules' --glob '!.git' --glob '!secret-scan*' .
```

Password-assignment sweep: only test fixtures with placeholder values matched
(`username: 'u', password: 'p'` in `src/web` service tests); no real credential
assignment found. Matches were filtered against `test`, `changeme`, `example`,
and `placeholder` markers before verdict.

## Verdict

**GREEN.** Zero secrets in properties, YAML, compose, scripts, and source.
`TierAuditSecretScanTest` (backend, passing) provides the in-suite counterpart:
no audit event carries secrets, tokens, passwords, or raw credential data.
