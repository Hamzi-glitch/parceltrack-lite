# Runtime Validation Report

**Generated**: 2026-12-05
**Target**: `/Users/zikri/ParceltrackLite/parceltrack-lite`

## Summary

| Step | Status | Exit Code | Details |
|---|---|---:|---|
| Baseline Maven tests | PASS | 0 | 145 tests passed |
| Startup with H2 fallback | PASS | 0 | H2 startup succeeded on port 8080 in 2.086 seconds |
| Playwright setup | PASS | 0 | Chromium installed |
| Browser journeys | PASS | 0 | 3 tests passed |

**Overall**: PASS

## Environment

- Docker: UNAVAILABLE — `docker info` failed
- Node.js: AVAILABLE — v26.13.1
- Playwright: AVAILABLE — Chromium installed
- Infra tier: FALLBACK (H2) — Docker/MySQL unavailable
- Browser tier: PRIMARY (Playwright)

## Browser evidence

- `e2e/login-role-access.spec.ts`
- `e2e/rejected-login.spec.ts`
- `e2e/seller-rider-workflow.spec.ts`

The three Playwright flows cover Seller login and role isolation, rejected login inputs, and the Seller → Admin → Rider parcel workflow.

## Known gaps

The H2 fallback does not validate MySQL/Flyway behavior. The browser report must be rerun against MySQL before production sign-off.
