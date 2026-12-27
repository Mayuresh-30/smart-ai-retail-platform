# Authentication Security Remediation Plan

**Assessment date:** 22 December 2026  
**Scope:** Owner registration, login, JWT issuance/validation, and authenticated owner/shop/customer APIs.  
**Assessment basis:** Project Markdown documentation and a read-only security review of the authentication implementation. This is a remediation plan, not an implementation or deployment sign-off.

## Executive assessment

The documented flow has a sound starting structure: owner passwords are BCrypt-hashed, login is handled through Spring Security, access tokens are short-lived, and owner/shop/customer APIs enforce owner-scoped access. However, the security review identified a high-risk signing-key exposure, no protection against repeated login guesses, and no server-side token/session revocation. These issues mean the authentication system is **not ready to be treated as production-secure** until the prioritized work below is completed and verified.

At assessment time there was a documentation/configuration discrepancy: `docs/backendJourney.md` said the application required `SMART_RETAIL_JWT_SECRET`, while the security review found a committed signing-key default in `backend/src/main/resources/application.yml`. The working tree now removes that fallback and requires the environment variable. The old value remains exposed in repository history, so key rotation is still an operational requirement.

## Findings and recommended solutions

| Priority | Finding | Risk | Corrective action |
|---|---|---|---|
| **P0 — Immediate** | A JWT HMAC signing key is committed in `backend/src/main/resources/application.yml` (reported at line 10). The verifier uses it to accept tokens; a person with the key could mint tokens for arbitrary owner IDs. | Unauthorized impersonation and access to another owner's data. Removing the value from the current file alone does not invalidate a key already exposed in repository history or deployments. | Treat the key as compromised. Generate a new cryptographically random key of at least 256 bits, remove all source-controlled/default signing material, and inject the key from a secret manager or protected environment configuration. Fail startup if it is missing, malformed, or too weak; never silently fall back to a known value. Rotate/revoke tokens signed by the old key. Keep independent keys per environment and document a controlled future rotation strategy. |
| **P1 — High** | Public login had no application-level throttling or failed-attempt protection. | Repeated password guesses could be submitted without an authentication-layer limit. | Add database-backed limits keyed by source IP and normalized account identity. Return a generic credential failure for account limits so account existence is not revealed; use 429 for IP limits. |
| **P1 — High** | JWTs had no server-checked session/revocation identifier. Logout could not invalidate an already-issued token before expiry. The project requirement FR-005 says owners can log out. | A copied or stolen token remained usable until expiration; logout was only client-side. | Include a session ID (`sid`) in each short-lived access JWT and persist its owner, expiry, and revocation state. Check it on each protected request; revoke the current session at logout and all sessions at logout-all. |

## Implementation sequence

### Phase 1 — Contain signing-key exposure

1. Inventory all profiles, environment variables, deployment settings, CI configuration, and repository history for JWT signing material. Do not copy any existing key into another configuration.
2. Generate a fresh production secret and deploy it through the approved secret store. Treat all tokens signed with the exposed key as invalid; coordinate deployment so old-key tokens cannot continue to authenticate.
3. Remove hard-coded/default secrets from tracked configuration. Require a valid secret at startup in non-test profiles and reject missing, weak, or incorrectly encoded values with a clear startup error.
4. Keep test signing material isolated to tests and ensure it cannot become a production fallback. Verify no secret is printed in logs, test reports, or startup diagnostics.
5. Update `docs/backendJourney.md` and the authentication section of `buildingPlan_11-11-26.md` after the effective configuration and rotation behavior are verified.

**Exit criteria:** No usable signing key is committed or supplied as a production default; production starts only with its externally supplied key; tokens signed with the old key are rejected; configuration tests cover absent and malformed keys.

### Phase 2 — Protect credential verification

1. Add a dedicated, configurable login-throttling policy keyed by both IP and normalized email/account identifier. Apply limits before expensive password checks and use shared database state so limits apply across instances using the same database.
2. Use a uniform status and message for unknown accounts and wrong passwords. Keep response timing and observable behavior from unnecessarily revealing whether an account exists.
3. Configure and document bounded fixed-window thresholds and reset behavior. The implemented policy allows five failures per normalized account and twenty per IP in fifteen minutes; account throttling returns the same generic 401 as invalid credentials, while the IP limit returns 429. Avoid permanent account lockout.
4. Emit privacy-safe security events for repeated failures and throttling; never log passwords, bearer tokens, or refresh tokens.

**Exit criteria:** Repeated attempts are throttled under the documented policy; attempts across instances sharing the database share the limit; normal login remains usable; account-specific throttling does not reveal account existence; tests cover account/IP boundaries.

### Phase 3 — Add revocable login sessions and logout

1. Keep the existing 15-minute access-token lifetime and define each login as a server-side session with the same absolute expiry. This implementation does not add refresh tokens; owners sign in again after expiry.
2. Persist session ID, owner ID, expiry, and revocation time. Include the session ID (`sid`) in each access JWT and check the session is active on every protected request.
3. Revoke the current session on logout and all sessions on logout-all. Keep bearer tokens out of URLs and logs, and require HTTPS in deployment.

**Exit criteria:** Logout invalidates the session server-side; logout-all revokes all owner sessions; revoked, expired, or missing-session tokens fail; session expiry is enforced; production schema includes the session table.

### Phase 4 — Verify authorization and production readiness

1. Preserve and test the current owner-scoping invariant: a valid identity may access only its own owner/shop/customer data. Resolve resources through the authenticated principal; never treat caller-supplied owner or shop IDs as proof of authorization.
2. Add or retain integration tests for registration, successful login, generic credential failure, absent/expired/tampered/legacy tokens, throttling, logout, logout-all, and cross-owner access denial.
3. Test effective configuration under test, development, and production profiles. Confirm production has no default key and that test-only keys/settings cannot be activated in production.
4. Review HTTPS enforcement, CORS allowlists, CSRF posture for the selected token transport, response/cache headers for authentication responses, sensitive-data logging, dependency updates, and operational secret rotation/recovery as release checks.
5. Update the authentication requirements/build documentation so FR-005 logout matches actual server behavior and all documented key/session behavior matches runtime configuration.

**Exit criteria:** Focused auth tests pass; the full backend suite still passes; owner/shop/customer isolation remains enforced; the production profile fails safely without secrets; operational procedures for key and session revocation are documented.

## Operational requirements before production

- Deploy a new Base64-encoded random key through the secret manager/environment; do not reuse the value previously committed.
- Apply `backend/src/main/resources/db/manual/V1__auth_security_tables.sql` before deploying to a database not managed by the development/test Hibernate settings.
- Use HTTPS for bearer-token traffic. If token transport changes to cookies, add and verify CSRF protections.
- The current design does not issue refresh tokens. Re-authentication is required when the access token/session expires.

## Documentation reviewed

This plan was informed by all project Markdown files present at assessment time:

- `README.md`
- `buildingPlan_11-11-26.md`
- `backend/HELP.md`
- `docs/01_Project_Vision.md`
- `docs/02_Business_Requirements.md`
- `docs/03_ADR_001_Modular_Monolith.md`
- `docs/04_Domain_Model.md`
- `docs/06_Database_Design.md`
- `docs/backendJourney.md`

The project requirements establish JWT-based login, protection of unauthorized resources, and logout. The build plan and backend journey document BCrypt password storage, 15-minute JWTs, owner-scoped access, and H2-backed authentication tests; the security review findings above must be resolved against the actual deployed configuration rather than inferred from those descriptions.

## Implementation status

The working tree removes the committed JWT key fallback, requires an externally supplied key, adds database-backed account/IP throttling, checks server-side session state for every bearer token, and implements rotating refresh tokens with reuse detection. Logout and logout-all revoke persisted sessions and refresh records. The full backend test suite passes (17 tests). Before production use, an operator still needs to generate and deploy a fresh key (the old key remains exposed in repository history), apply `backend/src/main/resources/db/manual/V1__auth_security_tables.sql` to the production database, enable the secure refresh-cookie mode behind HTTPS, and complete frontend refresh/CORS integration.
