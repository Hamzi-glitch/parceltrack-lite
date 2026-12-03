# M3 security test evidence: delivery update and admin dashboard

**Module:** M3, delivery update and admin dashboard (`com.parceltrack.delivery`)
**Owner:** Muhammad Hamzi Hariri bin Bahar
**Captured:** 2026-12-03, against `main` @ `f69411f` plus the oversize-upload fix in this branch
**Environment:** Spring Boot app on `http://localhost:8080`, MySQL 8.4 (fresh Docker container, Flyway V1–V6), Microsoft Edge (headless, driven by Playwright)
**Data:** synthetic accounts and parcels only

**Result: 14 / 14 checks passed.**

Each screenshot has a yellow caption bar at the top, added by the capture script. It states the test ID, the input, the expected result and the actual result, plus the page URL and capture time. Everything below the bar is the real application page. Checks marked **DB** were also confirmed by querying MySQL directly, not only by reading the page.

## Results

| ID | Test | Input | Expected | Actual | Result |
|---|---|---|---|---|---|
| M3-01 | IDOR: Rider views another Rider's parcel | `rider2` opens `GET /rider/parcels/1` (assigned to Rider User) | Generic 404, no parcel data | HTTP 404, recipient not shown | PASS |
| M3-02 | IDOR: Rider updates another Rider's parcel | `rider2` submits a forged `POST /rider/parcels/1/status` with their own valid CSRF token | 404; status unchanged | HTTP 404. **DB:** status `ASSIGNED`, 2 history rows (unchanged) | PASS |
| M3-03 | Previous Rider loses access after reassignment | Admin reassigns parcel 3; the previous Rider reopens it | 404 | HTTP 404 (was 200 before reassignment) | PASS |
| M3-04 | Status value tampering | Option value edited in DevTools to `DELIVERED` (skips a step) and `HACKED` | Both rejected | Both rejected with an error message | PASS |
| M3-05 | Failed delivery without a reason | Status `FAILED`, remarks empty | Rejected | "Please give a reason when a delivery fails." | PASS |
| M3-06 | SQL injection through the parcel ID | `/rider/parcels/1%20OR%201=1` and `/rider/parcels/1'--` | 400; no database error text | Both HTTP 400; no SQL or stack text on the page | PASS |
| M3-07 | Request without a CSRF token | Hidden `_csrf` field deleted from the status form | 403; status unchanged | HTTP 403. **DB:** status `OUT_FOR_DELIVERY`, 3 history rows (unchanged) | PASS |
| M3-08a | Upload `shell.php` | PHP web shell as proof of delivery | Rejected; nothing stored | Rejected | PASS |
| M3-08b | Upload `shell.php.jpg` | Same PHP code with a double extension | Rejected; nothing stored | Rejected | PASS |
| M3-08c | Upload a renamed non-image | A Windows `.exe` renamed to `renamed.png` | Rejected; nothing stored | Rejected | PASS |
| M3-08d | Upload a corrupted image | PNG with a valid header but truncated data | Rejected; nothing stored | "The image is corrupted or could not be read." | PASS |
| M3-08e | Upload an oversized image | `big.png`, 3 MB (limit is 2 MB) | Rejected with a clear message | "The photo is too large. Please upload a smaller JPG or PNG." | PASS |
| | | | | 08a–e: files in `uploads/` before = 0, after = 0 | |
| M3-08f/g | Control: genuine photo | Real 400×300 PNG | Accepted; stored under a random name; Admin can view it | Accepted, stored as `<uuid>.png`; Admin proof view HTTP 200 | PASS |
| M3-09 | Stored XSS in recipient data | Seller registers recipient `<script>alert(1)</script>`, address `<img src=x onerror=alert(2)>` | Shown as text; no script runs | 0 alert dialogs; page source contains escaped `&lt;script&gt;` | PASS |
| M3-10 | Admin pages are Admin-only (a Rider cannot assign parcels) | Rider and Seller open `/admin/dashboard` and `/admin/parcels` | 403 for all four | All four HTTP 403 | PASS |
| M3-11 | Database failure during a status update | MySQL stopped (`docker stop`) just before submitting | Generic error page, no stack trace; nothing half-saved | HTTP 500 generic page, no technical details. **DB** after restart: status `ASSIGNED`, 2 history rows | PASS |
| M3-12 | Audit trail | Admin opens the dashboard after M3-01 to M3-11 | Recent activity shows assignment, reassignment, status change, access denied, rejected upload, proof upload and proof view | All event types present | PASS |
| M3-13 | Simulated file-storage failure | Genuine PNG uploaded while the `uploads/` folder is made unwritable (Windows ACL deny-write for the app's account) | Generic "could not be saved" message; no file and no proof record | "The photo could not be saved. Please try again later." No technical details. **DB:** 0 proof rows; 0 files written | PASS |

The full machine-readable results are in [`results.json`](results.json).

## Coverage of the M3 Week 2 security tests (Project Master Plan, Section 8)

| Master plan test | Evidence |
|---|---|
| Upload `shell.php` is rejected | M3-08a |
| Upload `shell.php.jpg` is rejected | M3-08b |
| Upload a renamed non-image file is rejected | M3-08c |
| Upload an oversized image is rejected | M3-08e |
| Upload a corrupted image is rejected | M3-08d |
| Submit an invalid status value is rejected | M3-04, M3-05 |
| Update a parcel assigned to another Rider is refused | M3-01, M3-02, M3-03 |
| A Rider trying to assign a parcel is refused | M3-10 |
| SQL injection through the parcel ID fails | M3-06 |
| Opening the Admin dashboard without Admin permission is refused | M3-10 |
| A simulated file-storage failure rolls back safely | M3-13 (and M3-11 for a database failure) |
| Fix every failed test and retest it | See "Defects found and retested" below |

Additional checks beyond the plan: CSRF (M3-07), stored XSS (M3-09) and the audit trail (M3-12).

## Defects found and retested

| Defect | Found by | Fix | Retest |
|---|---|---|---|
| An upload over 2 MB showed a bare HTTP 413 "Something went wrong" page instead of a message. On Tomcat 11 the size failure happens inside Spring Security's CSRF filter, before the controller's exception handler can run. | Manual click-through, 2026-11-30 | `ProofUploadTooLargeFilter` redirects back to the parcel page with a fixed "too large" message | M3-08e PASS; `OversizeUploadRealServerTest` |
| An upload over 3 MB (the request-size limit) made the browser show "connection reset". Tomcat refuses to read more than 2 MB of a rejected request body by default, so the browser never received the redirect. | This evidence run, 2026-12-03 (first attempt of M3-08e failed) | `server.tomcat.max-swallow-size=20MB`, so Tomcat reads and discards the rest of the request and the redirect reaches the browser | M3-08e PASS on a clean rerun; also checked in Edge with 2.5 MB, 3.15 MB and 8 MB files |

## Automated equivalents

The same behaviour is covered by the test suite (144 tests, all passing):

- `DeliveryModuleIntegrationTest`: IDOR, reassignment, status rules, uploads, storage and database failure rollback
- `DeliveryAuditIntegrationTest`: audit events
- `FileStorageServiceTest`: file type, magic bytes, corrupted images, re-encoding, random names
- `OversizeUploadRealServerTest`: oversize uploads through a real embedded Tomcat

Run them with `./mvnw test` (or `mvnw.cmd test` on Windows).
