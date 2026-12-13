# Risk acceptance F2 - SCA closure

Date: 2026-12-13.
Scope: Branch 023-portal-ux-layout-fixes.
Gate: Constitution VI.

## Item 1 - OWASP Dependency-Check

Tool: OWASP Dependency-Check Maven plugin.
Job: `sca-dependencies` in `.github/workflows/security.yml`.
Command: `./mvnw -B org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`.
Missing credential: `NVD_API_KEY`.
Status: NOT_RUN in this environment.
Owner: Hirekaan Micheal Hemen.
Rationale: This environment has no NVD key. A full NVD feed download takes many hours. CI runs this job on push.
Expiry: 2026-12-27.
Remediation: Set `NVD_API_KEY` and re-run the job. Or accept the CI result at push time.

## Item 2 - Wiz scan

Tool: Wiz CLI.
Job: `wiz` in `.github/workflows/security.yml`.
Command: `./wizcli docker scan` and `./wizcli iac scan`.
Missing credentials: `WIZ_CLIENT_ID` and `WIZ_CLIENT_SECRET`.
Status: NOT_RUN in this environment.
Owner: Hirekaan Micheal Hemen.
Rationale: This environment has no Wiz secrets. CI runs this job on push.
Expiry: 2026-12-27.
Remediation: Set Wiz secrets and re-run the job. Or accept the CI result at push time.

## Coverage note

Local SCA cover: `npm audit` in `src/web`. Result: 0 vulnerabilities.
Full SCA cover: CI on push. CI writes the final verdict.
