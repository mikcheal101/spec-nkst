# Diff-Replay Procedure: Backend Behavior Parity

**Feature**: `016-java25-node26-upgrade`
**Task**: T009
**Method source**: `research.md` R-10, `data-model.md` Entity 5 (Diff-Run Report)
**Requirement**: FR-018
**Gate**: G-A (Phase A backend)

## 1. Purpose

This procedure proves that the Java 25 backend behaves exactly as the Java 21 backend. Record requests against the old runtime. Replay the same requests against the new runtime. Compare the responses. The result must show zero mismatches.

## 2. Prerequisites

Complete all steps in this section before capture.

1. Start old-runtime staging. Use the last verified Java 21 images for all three services.
2. Start new-runtime staging. Use the Java 25 candidate images for all three services.
3. Use the same database seed data on both stagings. Use the same environment variables on both stagings, except runtime tags and host ports.
4. Confirm that all services are healthy on both stagings:
   - Auth responds on port 81.
   - Api-service responds on port 82.
   - Announcement responds on port 83.
5. Confirm that contract and integration suites pass on both stagings. The suites are the primary gate. This diff run is the additional proof.
6. Record the image tags:
   - `oldRuntime`: Java 21 image tag per service.
   - `newRuntime`: Java 25 image tag per service.

## 3. Request capture

### 3.1 Capture targets

Capture traffic against old-runtime staging only.

| Service | Base URL | Endpoints to capture |
|---|---|---|
| auth | `http://<old-host>:81` | Sign-in, token refresh, token validation, step-up governance check, password-reset OTP request and confirm |
| api-service | `http://<old-host>:82` | Health check, member search, member read, member create and update, dashboard read, announcement-count read |
| announcement | `http://<old-host>:83` | Announcement list, announcement read, announcement create and update, announcement delete |

### 3.2 How to record request/response pairs

1. Send each request to old-runtime staging in a fixed order. Use the same authenticated principals as the E2E seed data.
2. For each request, record the method, path, query string, headers, and body. Do not record the `Authorization` header value. Replace it with the placeholder `<TOKEN>`.
3. For each request, record the full response: status code, headers, and body.
4. Save one file per request. Use UTF-8 encoding. Use JSON format.
5. Use this file naming:
   - `specs/016-java25-node26-upgrade/diff-capture/<service>-<NNN>-<method>-<path-slug>.json`
   - Example: `diff-capture/auth-001-POST-signin.json`
6. Number the files in replay order (`001`, `002`, `003`). Do not change the order after capture.
7. Capture write operations after read operations. This keeps database state changes in a known order.
8. Keep the T004 raw sample as the input for procedure validation (see section 7). Do not edit the T004 sample after validation passes.

## 4. Replay steps

Replay the captured requests against new-runtime staging.

1. Reset new-runtime staging to the same seed data used at capture.
2. Replay the captured files in file-name order (`001` first, then `002`). Do not skip files. Do not change the order.
3. For each file, send the same method, path, query string, and body to `http://<new-host>:<port>`. Use the port for the same service (81, 82, or 83).
4. Obtain a fresh auth token on new-runtime staging when the placeholder `<TOKEN>` occurs. Use the same user identity as the capture. Do not copy the old token value.
5. Record the new response: status code, headers, and body. Save it next to the capture file with suffix `.replay.json`.
6. If a request fails because the service is not healthy, stop the replay. Repair the staging. Reset the seed data. Restart the replay from `001`.

## 5. Comparison

1. Compare each response pair field by field: status code first, then headers, then body.
2. Compare JSON bodies by field value, not by byte order. Key order differences are not mismatches.
3. Exclude only the fields in the table below. Record each exclusion in the replay report with justification.

| Excluded field | Justification |
|---|---|
| `createdAt`, `updatedAt`, timestamps in headers (`Date`) | These values show wall-clock time. They change on each run. They do not show behavior change. |
| Generated UUIDs and database sequence IDs on create operations | These values are unique per database. They change after a seed reset. Compare all other fields of the created record. |
| JWT token strings and expiry (`exp`, `iat`) | These values contain signatures over timestamps. Compare the decoded claims except `exp` and `iat`. |
| Rate-limit remaining headers (`X-RateLimit-Remaining`, `Retry-After`) | These values show counter state. They change with request timing. Compare the limit value, not the remaining value. |

4. Do not exclude any other field without written approval. Record the approval in the replay report.
5. Count each differing non-excluded field as one mismatch. Record `requestCount` and `mismatches` per Entity 5.
6. Store the diff output per service in `specs/016-java25-node26-upgrade/diff-reports/<service>.md` (T021).

## 6. Zero-mismatch criterion

1. `mismatches` MUST equal zero for each service.
2. Any mismatch is a defect per FR-018. It is not a tolerance item. It is not a known difference.
3. A mismatch blocks Gate G-A. Do not close Gate G-A until all mismatches are resolved and the full replay shows zero mismatches.
4. When a mismatch occurs:
   - Stop the gate sign-off.
   - File a defect with the request file name, the old response, and the new response.
   - Fix the cause. Do not change the capture to hide the difference.
   - Reset seed data. Repeat the full replay from `001`.
5. The Diff-Run Report for each service MUST contain: `service`, `oldRuntime`, `newRuntime`, `requestCount`, `mismatches` (zero), and `report` (link to the stored diff output).

## 7. Validation of this procedure

Validate this procedure against the T004 sample before T021.

1. Take the T004 raw sample as input. Do not create new traffic for validation.
2. Run sections 4 and 5 of this procedure on the T004 sample: replay in order, compare field by field, apply only the exclusions in section 5.
3. Confirm that the procedure produces a complete Diff-Run Report with all Entity 5 fields.
4. Confirm that the exclusion justifications are recorded in the validation report.
5. If any step is unclear or cannot be completed with the T004 sample, correct this procedure first. Then repeat the validation.
6. Start T021 only after validation passes.
