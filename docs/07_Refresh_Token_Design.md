# Refresh Token Design and Implementation Plan

## Goal

Use short-lived access JWTs and revocable refresh tokens so owners do not need to enter credentials every 15 minutes, while logout and logout-all remain server-side enforced.

The implementation follows the project's existing modular-monolith structure and its server-side auth-session model.

## Implementation Status

Refresh-token implementation complete hai. Ye document ab future design ke saath actual implemented behavior describe karta hai.

## Current State

- Login verifies BCrypt credentials and applies database-backed account/IP throttling.
- A login creates an `auth_session` record.
- The access JWT contains the owner ID and session ID.
- The JWT is valid for 15 minutes.
- Every protected request verifies that the JWT session is active and not revoked or expired.
- Logout revokes the current session.
- Logout-all revokes every session for an owner.
- Login also issues an opaque refresh token.
- Refresh token state is persisted using only a SHA-256 hash.

## Implemented Behavior

The system will issue:

| Credential | Lifetime | Storage | Purpose |
|---|---:|---|---|
| Access JWT | 15 minutes | Frontend memory | Calls protected APIs |
| Refresh token | 7 days idle / 30 days absolute | HttpOnly cookie + database hash | Reissues access and refresh credentials |

The 7-day lifetime is idle lifetime: inactivity beyond 7 days requires login. The 30-day lifetime is absolute lifetime: a session must log in again after 30 days even if refreshed repeatedly.

## Simple End-to-End Walkthrough

### 1. New shop owner registers

The owner sends `POST /api/owners` with profile and password data. The backend validates the request, checks duplicate email/phone values, hashes the password with BCrypt, and saves the owner. The password is never returned or stored in raw form.

The owner then logs in before creating or managing a shop.

### 2. Login

The owner sends `POST /api/auth/login`.

The backend:

1. Checks the account/IP login buckets.
2. Verifies the email/password with Spring Security and BCrypt.
3. Creates a server-side `auth_session`.
4. Creates a 15-minute access JWT containing the owner ID and session ID.
5. Creates a cryptographically random refresh token.
6. Stores only a SHA-256 hash of the refresh token.
7. Returns the access JWT in JSON.
8. Returns the refresh token in an `HttpOnly; Secure=production; SameSite=Strict` cookie.

The browser cannot read or modify the refresh token through JavaScript.

### 3. Protected shop API request

The frontend sends:

```text
Authorization: Bearer <accessJwt>
```

The backend verifies the JWT signature and expiry, reads the owner ID and session ID, and checks that the matching `auth_session` is still active. Only then can it authorize shop/customer operations.

### 4. Access JWT expires

After 15 minutes, protected APIs return 401.

The frontend calls:

```text
POST /api/auth/refresh
```

The browser sends the refresh cookie automatically. The backend:

1. Hashes the presented refresh token.
2. Finds the matching refresh record.
3. Checks idle expiry, absolute expiry, owner, family, session, and revocation state.
4. Revokes the old refresh record.
5. Creates a replacement refresh record in the same family.
6. Returns a new 15-minute access JWT.
7. Replaces the refresh cookie.

The frontend retries the original API request once with the new access JWT.

### 5. 7-day and 30-day limits

- The latest refresh token expires after 7 days of inactivity.
- The complete login session expires 30 days after login.
- A repeated refresh cannot bypass the 30-day absolute limit.
- Expiry or invalid reuse causes 401 and clearing of the refresh cookie.

### 6. Refresh-token theft/reuse

Refresh tokens rotate. If Token A is used after Token B replaced it, the backend identifies reuse of a rotated record and revokes:

- The complete refresh-token family.
- The associated server-side auth session.
- Future use of the associated access JWT.

The owner must log in again.

### 7. Logout

`POST /api/auth/logout` uses the access JWT `sid` claim to revoke only the current session and that session's refresh records. The browser refresh cookie is expired.

### 8. Logout-all

`POST /api/auth/logout-all` revokes every session and refresh-token record owned by that owner. All device sessions become invalid, and the current refresh cookie is expired.

## Security Model

- Refresh tokens are cryptographically random opaque values, not JWTs.
- Only the SHA-256 hash is stored in the database.
- Refresh token rotation is mandatory: every successful refresh revokes the old token and returns a replacement.
- A refresh-token family is a chain of tokens created by one login.
- Reuse of an already-replaced token revokes the entire family and the associated login session.
- Logout revokes the current session and all refresh tokens in that session.
- Logout-all revokes every session and refresh token for the owner.
- The refresh cookie is `HttpOnly`, `Secure` in production, `SameSite=Strict`, and restricted to `/api/auth`.
- Raw refresh tokens are never put in URLs, JSON responses, logs, or analytics.

## Data Model

Existing `auth_session` will represent the login/session lifecycle. Its `expires_at` becomes the 30-day absolute refresh-session expiry.

Add `auth_refresh_token`:

| Column | Meaning |
|---|---|
| `id` | Internal token record UUID |
| `session_id` | Session that owns the token |
| `owner_id` | Owner for fast revocation and authorization |
| `token_hash` | SHA-256 hash of the random refresh token |
| `family_id` | Rotation chain identifier |
| `expires_at` | 7-day idle expiry for this token |
| `absolute_expires_at` | 30-day absolute session expiry |
| `revoked_at` | Rotation/logout revocation time |
| `replaced_by_token_id` | Token record that replaced this token |
| `created_at` | Audit/creation time |

Indexes cover owner, session, expiry, family, and the unique token hash.

## Login Flow

```text
POST /api/auth/login
  -> Verify credentials and login throttles
  -> Create auth_session
  -> Create access JWT
  -> Generate random refresh token
  -> Store SHA-256 refresh-token hash
  -> Set HttpOnly refresh cookie
  -> Return access JWT and owner
```

The JSON login response continues to contain `accessToken`, `tokenType`, `expiresInSeconds`, and `owner`. The refresh token is not returned as JSON.

## Refresh Flow

```text
POST /api/auth/refresh
  -> Read refresh_token cookie
  -> Hash the presented token
  -> Find the database record
  -> Confirm session, owner, expiry, and revocation state
  -> Detect reuse of a replaced/revoked token
  -> Revoke the old refresh record
  -> Create a replacement refresh record in the same family
  -> Create a new access JWT for the same session
  -> Replace the refresh cookie
  -> Return access JWT and owner
```

An invalid, expired, revoked, or reused refresh token returns HTTP 401 and removes the cookie.

## Theft/Reuse Detection

Normal refresh looks like this:

```text
Token A -> refresh -> Token A revoked -> Token B issued
```

If Token A is submitted again:

```text
Reuse detected -> revoke the family
               -> revoke auth_session
               -> invalidate current access/refresh credentials
               -> require login
```

This is a deliberate trade-off: one false or delayed replay revokes the device session, but prevents a stolen token from remaining useful.

## Logout Flow

### Logout current session

1. Use the `sid` claim from the authenticated access JWT.
2. Confirm the session belongs to the authenticated owner.
3. Revoke the session.
4. Revoke refresh records for that session.
5. Expire the refresh cookie.

### Logout-all

1. Use the authenticated owner ID.
2. Revoke every session owned by that owner.
3. Revoke every refresh record owned by that owner.
4. Expire the refresh cookie.

## Configuration

The default application configuration will use:

```text
SMART_RETAIL_JWT_EXPIRATION_MS=900000
SMART_RETAIL_REFRESH_EXPIRATION_MS=604800000
SMART_RETAIL_REFRESH_ABSOLUTE_EXPIRATION_MS=2592000000
SMART_RETAIL_REFRESH_COOKIE_SECURE=false
```

`SMART_RETAIL_REFRESH_COOKIE_SECURE=true` is required in HTTPS production. The cookie name will remain `refresh_token`.

Existing `SMART_RETAIL_JWT_SECRET` remains mandatory.

## Frontend Contract

When an API call returns 401:

1. Call `POST /api/auth/refresh` with credentials/cookies enabled.
2. Store the new access token only in memory or a protected frontend state mechanism.
3. Retry the original request once.
4. Deduplicate concurrent refresh calls so one 401 storm does not cause repeated rotation.
5. If refresh fails, clear authentication state and redirect to login.

The browser must send cookies to the refresh endpoint. CORS must allow the exact frontend origin and credentials.

## Implementation Sequence

1. Add refresh-token entity, repository, hash utility, and database schema.
2. Add refresh configuration and cookie settings.
3. Update login to create a refresh record and set the cookie.
4. Add `/api/auth/refresh` with rotation and reuse detection.
5. Update logout/logout-all to revoke refresh records.
6. Permit refresh in Spring Security while keeping it stateless.
7. Add tests for success, reuse, expiry, logout, logout-all, cookie behavior, and owner/session mismatch.
8. Run the complete backend test suite and inspect the diff.

## Verification Matrix

| Scenario | Expected result |
|---|---|
| Successful login | Access JWT + refresh cookie + active session |
| Valid refresh | New access JWT + rotated refresh cookie |
| Expired refresh | 401 and cleared cookie |
| Revoked refresh | 401 and cleared cookie |
| Reuse of rotated refresh token | Entire family/session revoked |
| Logout | Current access and refresh credentials invalid |
| Logout-all | All owner access and refresh credentials invalid |
| Cross-owner token reuse | 401; no cross-owner access |
| Concurrent refresh | Only one token rotation succeeds |

## Out of Scope for the First Release

- OAuth/social login
- WebAuthn/passkeys
- Device-management UI
- Push notifications
- Refresh-token encryption at rest
- Key rotation for refresh-token signing (refresh tokens are random opaque values)

## Production Requirements

- Generate and deploy a strong JWT signing secret.
- Apply or migrate the `auth_refresh_token` table.
- Set refresh cookie secure mode to true.
- Require HTTPS.
- Configure CORS with the exact production frontend origin and credentials.
- Schedule cleanup of revoked and expired refresh records.
- Never commit `.env`, database credentials, or refresh tokens.
