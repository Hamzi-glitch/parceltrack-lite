# Week 2 Security Test Evidence

Date: 2026-12-01

| Deliverable | Input | Expected | Actual | Evidence |
|---|---|---|---|---|
| Login lockout | Same account receives 5 wrong passwords | Fifth failure locks account for 15 minutes | Account locked after 5 failures | `UserAuditIntegrationTest#repeatedFailuresLockAccountAndAuditSuccessAndFailure` |
| Failed login audit | Wrong password | `LOGIN_FAILED` audit row is written; no password is stored | Audit row written | `UserAuditIntegrationTest#repeatedFailuresLockAccountAndAuditSuccessAndFailure` |
| Successful login audit | Valid Seller credentials | `LOGIN_SUCCESS` audit row is written; no password is stored | Audit row written | `UserAuditIntegrationTest#successfulLoginIsAuditedWithoutPassword` |
| Weak password | `password123` | Rejected by server-side password policy | Rejected; uppercase/lowercase/digit/special rule reported | `UserAuditIntegrationTest#weakPasswordIsRejected` |
| SQL injection username | `' OR '1'='1` | Normal login failure, no data access or server error | Redirected to `/login?error` | `UserAuditIntegrationTest#sqlInjectionUsernameIsRejectedAsNormalLoginFailure` |
| Role protection | Seller opens `/admin/dashboard`; Rider opens `/seller/parcels` | Access denied | `403 Forbidden` | `UserAuditIntegrationTest#wrongRoleCannotOpenProtectedPages` |
| Overlong input | 101-character registration full name | Validation rejects input | Registration form re-rendered with no redirect | `UserAuditIntegrationTest#overlongRegistrationInputIsRejected` |
| Script input | `<script>alert('xss')</script>` as Rider name | Rendered as text, never executed | Response escaped script and raw `<script>` text was absent | `UserAuditIntegrationTest#riderCreationEscapesScriptInputAsText` |
| Reused old session | Logout, then reuse previous MockHttpSession | Session denied and login returned | Reused session redirected to `/login` | `UserAuditIntegrationTest#logoutInvalidatesTheOldSession` |

## Verification

Command:

```bash
./mvnw test
```

Result: 138 tests passed, 0 failures, 0 errors, 0 skipped.
