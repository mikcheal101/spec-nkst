# Baseline API — announcement module (T003)

**Branch**: `024-web-portal-access-hardening`
**Date (UTC)**: 2026-12-14
**Module**: `src/api/announcement/` (`com.mikkytrionze:announcement:0.0.1-SNAPSHOT`)
**Command**: `./mvnw verify` (wrapper present, executable)

## Result

- Exit code: 0 — BUILD SUCCESS
- Time: 02:03 min, finished 2026-12-14T00:30:41+01:00
- Surefire: Tests run 179, Failures 0, Errors 0, Skipped 0
- JaCoCo report: 29 classes analyzed — OK
- JaCoCo check: All coverage checks have been met — PASS
- Checkstyle 3.6.0: Audit done, 0 violations — PASS
- SpotBugs 4.9.8.5: BugInstance 0, Error 0 — PASS
- Artifact: `target/announcement-0.0.1-SNAPSHOT.jar` (repackaged)

## Notes

- One non-blocking warning: `jvnet-nexus-releases` metadata transfer failed (PKIX certificate path) — does not fail build.
- `git status --porcelain` after run shows only `?? specs/024-web-portal-access-hardening/`; `git diff --stat` empty — no source files modified.
- Slowest class: `performance.AnnouncementPerformanceBudgetTest` 54.27s (1 test).
