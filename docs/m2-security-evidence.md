# M2 Security Test Evidence: Parcel registration and public tracking

Owner: Wan Norsiddiqin bin Wan Sharima Azman (306496)
Date: 2026-12-05

All data below is synthetic. Screenshots are in `docs/evidence/m2/`.

## Test cases (master plan, M2)

| # | Test case | Input | Expected | Actual | Automated test | Screenshot | OWASP |
|---|---|---|---|---|---|---|---|
| 1 | SQL injection in Seller search | `' OR '1'='1` | Only the Seller's own matching parcels; no error | No extra parcels, no error page | `ParcelModuleIntegrationTest#sqlInjectionInSearchReturnsNothingExtraAndNoError` | `m2-01-sqli-search.png` | A03 Injection |
| 2 | XSS in recipient name and address | `<script>alert(1)</script>` | Saved and shown as plain text; script never runs | Text shown escaped; no popup | `ParcelModuleIntegrationTest#scriptInTheRecipientNameAndAddressIsShownAsTextNotRun` | `m2-02-xss-name.png` | A03 Injection |
| 3 | Invalid phone | `abc123` | Validation error; nothing saved | Field error shown; no parcel created | `ParcelFormValidationTest#invalidPhonesAreRejected` | `m2-03-invalid-phone.png` | A04 Insecure Design |
| 4 | Negative weight | `-5` | Validation error; nothing saved | Field error shown | `ParcelFormValidationTest#invalidWeightsAreRejected` | `m2-04-negative-weight.png` | A04 Insecure Design |
| 5 | Non-numeric weight | `abc` | Friendly message, no technical error | Friendly field error shown | `ParcelModuleIntegrationTest#nonNumericWeightShowsAFriendlyMessageNotATechnicalOne` | `m2-05-text-weight.png` | A04 Insecure Design |
| 6 | Overlong address | 256+ characters | Validation error; nothing saved | Field error shown | `ParcelFormValidationTest#overlongAddressIsRejectedButTheLimitItselfIsAccepted` | `m2-06-long-address.png` | A04 Insecure Design |
| 7 | Seller changes the parcel ID in the URL | `/seller/parcels/{another Seller's id}` | Same generic "not found" page as a missing parcel | Generic 404, identical to a missing id | `ParcelModuleIntegrationTest#sellerChangingTheParcelIdCannotReachAnotherSellersParcel` | `m2-07-idor-404.png` | A01 Broken Access Control |
| 8 | Guessed tracking numbers | 11 lookups in one minute | First 10: generic "not found"; 11th: HTTP 429, generic message, `Retry-After: 60` | 429 with generic message; one `TRACKING_RATE_LIMITED` audit row | `TrackingRateLimitIntegrationTest#guessingIsStoppedAfterTenLookupsWithAGenericMessage` | `m2-08-rate-limited.png`, `m2-09-429-header.png` | A07 Identification and Authentication Failures (automated attacks) |
| 9 | Fake `X-Forwarded-For` to dodge the limit | New header value on each request | Limit still applies | Still 429 | `TrackingRateLimitIntegrationTest#aFakeForwardedForHeaderDoesNotResetTheLimit` | (automated only) | A04 Insecure Design |
| 10 | Public tracking never shows recipient data | Logged out, real tracking number | Status history only; no name, phone or address in page or source | 0 matches for name, phone and address in page source | `ParcelModuleIntegrationTest#publicTrackingShowsStatusHistoryButNeverRecipientDetails` | `m2-10-track-history.png`, `m2-11-source-no-recipient.png` | A01 Broken Access Control |
| 11 | Unknown, malformed and injected tracking numbers | `PT-AAAA-BBBB-CCCC`, `101`, `' OR '1'='1` | Same generic answer for every miss; typed value not echoed | Same 404 page for all | `ParcelModuleIntegrationTest#unknownMalformedAndInjectedTrackingNumbersAllGetTheSameGenericAnswer` | (automated only) | A01 / A03 |
| 12 | Registration without CSRF token | POST without `_csrf` | Refused (403) | 403 | `ParcelModuleIntegrationTest#registrationWithoutACsrfTokenIsRefused` | (automated only) | A01 Broken Access Control |
| 13 | Rider opens Seller pages | Rider opens `/seller/parcels` | 403 | 403 | `ParcelModuleIntegrationTest#riderCannotUseSellerPages` | (automated only) | A01 Broken Access Control |
| 14 | Tracking numbers cannot be predicted | 10,000 generated numbers | All different; `PT-XXXX-XXXX-XXXX` from `SecureRandom`, never the database id | All unique, correct format | `TrackingNumberGeneratorTest#tenThousandNumbersAreAllDifferent` | (automated only) | A04 Insecure Design |

## End-to-end check with M3

A parcel registered by the Seller was assigned by the Admin and updated by the Rider. Public `/track` showed every status
in order, with no recipient data.

| Status reached | Shown on /track | Screenshot |
|---|---|---|
| Registered, Assigned, Out for Delivery | Yes (checked 2026-12-01) | `m2-10-track-history.png` |
| Delivered (with proof photo) | Yes (checked 2026-12-05) | `m2-12-track-delivered.png` |
| Failed (with remarks; remarks not shown publicly) | Yes (checked 2026-12-05) | `m2-13-track-failed.png` |

## Clean database from migrations

The `parceltrack` database was dropped and recreated empty, then the app was started. Flyway applied V1 to V6 with no
errors, and the demo flow worked on the new database.

Result: Passed 2026-12-05. Flyway applied V1 to V6 to an empty database; a parcel was registered afterwards (screenshot `m2-14-flyway-clean-start.png`).

## Verification

Command:

```powershell
.\mvnw.cmd test
```

Result: 145 tests run, 0 failures, 0 errors, 0 skipped (2026-12-05).

## Known limits

- The tracking rate limit is kept in memory: it resets when the app restarts and is not shared between several app
  instances. This project runs as one instance.
- Deleting or anonymising recipient data 12 months after delivery (plan policy P3) is not implemented and has no owner yet.
