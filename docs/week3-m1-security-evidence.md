# Week 3 — M1 Security Test Evidence

Date: 2026-12-05

| Test case | Input | Expected | Actual | Evidence |
|---|---|---|---|---|
| Seller login | Seller demo credentials | Login requires password change, then redirects to Seller parcels | Redirected to `/change-password`; after successful change redirected to `/seller/parcels` | `UserAuditIntegrationTest#temporaryRiderMustChangePasswordBeforeAccessingOtherPages` |
| Role protection | Seller opens `/admin/dashboard` | `403 Forbidden` | `403 Forbidden` | `UserAuditIntegrationTest#wrongRoleCannotOpenProtectedPages` |
| Role protection | Rider opens `/seller/parcels` | `403 Forbidden` | `403 Forbidden` | `UserAuditIntegrationTest#wrongRoleCannotOpenProtectedPages` |
| Login lockout | Five wrong passwords | Account locked for 15 minutes | Fifth failure locks account | `UserAuditIntegrationTest#repeatedFailuresLockAccountAndAuditSuccessAndFailure` |
| SQL injection login | `' OR '1'='1` | Normal login failure | Redirected to `/login?error` | `UserAuditIntegrationTest#sqlInjectionUsernameIsRejectedAsNormalLoginFailure` |
| XSS Rider name | `<script>alert('xss')</script>` | Rendered as text, script not executed | Escaped HTML returned | `UserAuditIntegrationTest#riderCreationEscapesScriptInputAsText` |
| Reused session | Logout then reuse prior session | Session denied | Redirected to `/login` | `UserAuditIntegrationTest#logoutInvalidatesTheOldSession` |
| Weak password | `password123` | Rejected by password policy | Rejected by server | `UserAuditIntegrationTest#weakPasswordIsRejected` |

## Baseline verification

```bash
./mvnw test
```

Result: 145 tests passed, 0 failures, 0 errors, 0 skipped.

## Browser verification

Command:

```bash
npx playwright test
```

Result: 3 browser tests passed, 0 failures, 0 errors, 0 skipped.

## Demo environment

Docker was unavailable in this environment, and Playwright Chromium was installed successfully. The runtime browser tier uses H2 only as a local fallback; MySQL and Flyway fidelity must be verified in the final demonstration environment.
