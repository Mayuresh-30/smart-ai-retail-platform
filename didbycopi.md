# Auth Security Changes — Senior Engineer Walkthrough (Hinglish)

**Date:** 27 December 2026  
**Scope:** Pichhle request ke baad kiye gaye authentication/security changes, unka reason, request flow, database design, tests, learnings, aur production rollout.

> **Short version:** Project mein registration, BCrypt password hashing, Spring Security login aur JWT-protected APIs already the. Authentication remediation ke baad signing key externalized hai, login attempts database-backed throttle hote hain, access JWT server-side session se bind hai, aur refresh-token rotation/logout/reuse detection implemented hai. Category aur Product/inventory vertical slices complete hain. Full backend suite **32 tests** ke saath passing hai; production mein key rotation, DB migrations, HTTPS/CORS aur frontend refresh integration abhi release work hai.

## 1. Pehle project ki condition kya thi?

Project ka base auth structure already useful tha:

- `POST /api/owners` registration ke liye public tha.
- Password BCrypt se hash hoke database mein save hota tha.
- `POST /api/auth/login` Spring Security ke through email/password verify karke JWT return karta tha.
- JWT bearer token protected owner/shop/customer APIs mein use hota tha.
- Owner aur shop/customer requests par ownership checks the.
- JWT expiry short thi, normally 15 minutes.

Lekin senior review mein flow ko “working” aur “production-secure” alag cheez samajhna zaroori tha. Us waqt yeh gaps the:

1. **Signing key source config mein present tha.** Agar repo ya history kisi aur ko milti, attacker valid signature wale JWT forge kar sakta tha.
2. **Login guessing par application-level limit nahi thi.** Repeated password guesses ko rokne wali account/IP throttle nahi thi.
3. **JWT revoke nahi ho sakta tha.** Token expire hone tak valid rehta; client se token delete karna server ko kuch nahi batata. Requirements mein logout tha, par server-side logout behavior nahi tha.
4. **Docs aur runtime config mein mismatch tha.** Kuch docs environment secret ki baat kar rahe the, lekin review ne source config mein key dekhi.

Yeh table before/after ko quickly summarize karti hai:

| Area | Changes se pehle | Ab working tree mein |
|---|---|---|
| JWT key | Source config mein signing-key value | `SMART_RETAIL_JWT_SECRET` required; config mein default key nahi |
| Login guessing | App-level account/IP protection nahi | DB-backed account/IP attempt counters |
| Token claims | Owner identity aur expiry | Owner identity, expiry, plus session ID (`sid`) |
| Protected request | Signature/expiry verify karke owner load | Signature/expiry + persisted session active check + owner load |
| Logout | Client token discard karta tha | `/logout` current session revoke karta hai; `/logout-all` owner ke sessions revoke karta hai |
| Expired login | Access token expires | Access token aur uska server-side session same expiry par expire |
| Refresh credentials | Refresh endpoint nahi tha | HttpOnly refresh cookie; 7-day idle + 30-day absolute expiry; rotation aur reuse revocation |
| Production readiness | Key aur revocation handling unclear | Code hardened; key rotation, SQL migration aur deployment verification abhi operator action hai |

## 2. Kya change hua aur kyun?

### A. JWT key ab source config mein nahi hai

Updated: `backend/src/main/resources/application.yml`

```yaml
app:
  security:
    jwt:
      secret: ${SMART_RETAIL_JWT_SECRET}
      expiration-ms: ${SMART_RETAIL_JWT_EXPIRATION_MS:900000}
```

`SMART_RETAIL_JWT_SECRET` required hai; secret missing ho to application ko startup fail karna chahiye, known/default key se chalna nahi chahiye. `JwtTokenService` Base64 key decode karke JJWT ke HMAC key validation ko use karta hai. HMAC key 256-bit minimum se chhoti ho to library reject karti hai.

**Important:** File se key hatana purani Git history ko clean nahi karta. Pehle exposed key ko compromised samjho, nayi random Base64 key secret manager/environment mein set karo, aur old key se signed tokens ko invalidate karo. Nayi key ko kabhi repo, screenshot, chat log, ya application log mein paste mat karo.

### B. Login attempts throttle kiye

Added/updated:

- `LoginRateLimitService`
- `LoginRateLimitException`
- `GlobalExceptionHandler`
- `application.yml`

Default policy:

- **5 failed attempts per normalized email**
- **20 failed attempts per source IP**
- **15-minute window**

Email ko trim + lowercase karke same account ke casing variants ko ek limiter key mein map kiya jata hai. Database mein raw email/IP store karne ke bajaye scoped SHA-256 key store hoti hai. Yeh plain values ko table se hataata hai, lekin hash ko complete anonymity mat samajhna—low-entropy identifiers ko guessing se correlate kiya ja sakta hai, isliye table phir bhi sensitive operational data hai.

Wrong password aur unknown account dono generic **401 `Invalid email or password`** return karte hain. Account threshold cross hone par bhi generic 401 hi rehta hai, taaki response se account existence reveal na ho. IP threshold par **429 Too Many Requests** aata hai.

Database counters shared database use karne wale instances ke beech common hote hain. Isliye har replica ka alag in-memory limiter nahi banta. Expired buckets hourly scheduled cleanup se remove hote hain.

### C. JWT ko revocable server-side session se bind kiya

Added/updated:

- `AuthSession` entity aur `AuthSessionRepository`
- `JwtTokenService`
- `JwtAuthenticationFilter`
- `OwnerPrincipal`
- `AuthService` aur `AuthController`

Login par random session ID (`sid`) banta hai. Database mein owner ID, expiry aur revocation time store hote hain; JWT mein owner ID subject (`sub`) aur wahi `sid` hota hai. Har protected request par signature aur expiry ke baad session table check hoti hai. Missing, revoked, expired, ya unknown session wala token reject hota hai.

Naye endpoints:

- `POST /api/auth/logout` — current session revoke.
- `POST /api/auth/logout-all` — is owner ke saare active sessions revoke.

Is implementation mein refresh-token endpoint bhi implemented hai. Access token 15 minutes baad expire hota hai aur `/api/auth/refresh` uska HttpOnly cookie-based refresh flow chalata hai. Refresh rotation aur reuse detection implemented hain; 30-day absolute aur 7-day idle expiry future UI ko re-login/re-authentication ka state handle karne ko batati hain.

## 3. End-to-end code flow

### Registration

```mermaid
sequenceDiagram
    actor Owner
    participant API as OwnerController
    participant Service as OwnerService
    participant Encoder as BCryptPasswordEncoder
    participant DB as Owner table

    Owner->>API: POST /api/owners (email, password, profile)
    API->>Service: validated request
    Service->>Encoder: encode(raw password)
    Encoder-->>Service: password hash
    Service->>DB: persist owner with hash
    DB-->>API: saved owner DTO (no password)
    API-->>Owner: 201 Created
```

Password raw form mein persist ya response nahi hota. Login ke time BCrypt submitted password ko stored hash ke against verify karta hai.

### Login and attempt limits

```mermaid
sequenceDiagram
    actor Owner
    participant API as AuthController
    participant Limit as LoginRateLimitService
    participant Security as Spring AuthenticationManager
    participant DB as MySQL/H2
    participant Auth as AuthService/JwtTokenService

    Owner->>API: POST /api/auth/login
    API->>Limit: check IP threshold
    Limit->>DB: read IP bucket
    API->>Limit: check normalized-account threshold
    Limit->>DB: read account bucket
    API->>Security: authenticate(email, password)
    alt Invalid credentials
        Security-->>API: authentication failure
        API->>Limit: increment hashed email + IP counters
        Limit->>DB: atomic counter upsert
        API-->>Owner: generic 401
    else Valid credentials
        Security-->>Auth: authenticated OwnerPrincipal
        Auth->>DB: create auth_session with expiry
        Auth-->>Owner: access JWT containing sub + sid
    end
```

Flow ka important part: authentication attempt se pehle existing buckets check hote hain; failed credentials par account aur IP counters atomically increment hote hain. Successful login account failure bucket clear karta hai. Account throttled hone par password verification skip hota hai, response generic rehta hai, aur request IP counter mein account hota hai.

### Protected API request and logout

```mermaid
flowchart TD
    A[Request with Authorization Bearer token] --> B[JWT signature and expiry verify]
    B -->|invalid / expired| X[401 response]
    B -->|valid| C[Read sub and sid claims]
    C --> D{Session exists, active, same owner, not expired?}
    D -->|No| X
    D -->|Yes| E[Load OwnerPrincipal and set Spring Security context]
    E --> F[Controller and owner/shop authorization checks]
    F --> G[API response]

    H[POST /api/auth/logout] --> I[Authenticate current bearer token]
    I --> J[Set current auth_session.revoked_at]
    J --> K[Next request with same JWT returns 401]
```

`SecurityConfig` ka HTTP session mode stateless hi rehta hai—server-side HTTP session cookie nahi banayi. Lekin JWT revoke karne ke liye application apna `auth_session` record check karti hai. “Stateless HTTP session” ka matlab “revocation ke liye koi server state hi nahi” nahi hota.

## 4. Database/schema design

Migration script: `backend/src/main/resources/db/manual/V1__auth_security_tables.sql`

### `auth_session`

| Column | Role |
|---|---|
| `id` (`VARCHAR(36)`, PK) | Random UUID-style session ID; JWT `sid` se match |
| `owner_id` (`BIGINT`, FK → `owner.id`) | Session ka owner |
| `expires_at` (`TIMESTAMP`) | Session/access JWT ka absolute expiry |
| `revoked_at` (`TIMESTAMP`, nullable) | `NULL` means active; value means revoked |

Indexes `owner_id` aur `expires_at` par hain: owner ke saare sessions revoke karna aur old sessions cleanup karna efficient hota hai.

### `auth_login_attempt_bucket`

| Column | Role |
|---|---|
| `bucket_key` (`CHAR(64)`, PK) | SHA-256 hex of scope + normalized identifier |
| `window_start` (`TIMESTAMP`) | Current attempt window ka start |
| `failed_attempts` (`INTEGER`) | Window ke andar failed authentication count |

`window_start` cleanup ke liye indexed hai. Login counter update MySQL `ON DUPLICATE KEY UPDATE` statement se hota hai, taaki concurrent requests par counter read-then-write race na ho. Test H2 URL `MODE=MySQL` use karta hai, isliye wahi SQL dialect test mein exercise hota hai.

```mermaid
erDiagram
    OWNER ||--o{ AUTH_SESSION : "has sessions"
    AUTH_SESSION {
        varchar id PK
        bigint owner_id FK
        timestamp expires_at
        timestamp revoked_at
    }
    AUTH_LOGIN_ATTEMPT_BUCKET {
        char bucket_key PK
        timestamp window_start
        int failed_attempts
    }
```

`AUTH_LOGIN_ATTEMPT_BUCKET` intentionally owner relation nahi rakhta: account keys aur IP keys dono same table mein scoped hashes ke roop mein store hote hain.

## 5. Main files aur unki responsibility

| File | Responsibility |
|---|---|
| `backend/src/main/resources/application.yml` | External JWT secret, expiry aur login throttle defaults |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/AuthService.java` | Login, session creation, logout/logout-all orchestration |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/JwtTokenService.java` | JWT sign/verify; `sub`, `sid`, issued-at aur expiry claims |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/LoginRateLimitService.java` | Shared database counters, thresholds, hashed keys, cleanup |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/security/JwtAuthenticationFilter.java` | Bearer validation + active session check per protected request |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/entity/AuthSession.java` | Persisted session state |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/repository/AuthSessionRepository.java` | Active-session query and owner-wide revocation |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/controller/AuthController.java` | Login, logout, logout-all HTTP endpoints |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/GlobalExceptionHandler.java` | Generic 401 credential response and 429 throttle response |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/auth/controller/AuthControllerTest.java` | Authentication, throttling, revocation and ownership integration coverage |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/customer/controller/CustomerControllerTest.java` | Uses the real login flow to get a session-bound token |
| `plan.md` | Full findings, prioritization and remediation/rollout plan |

## 6. Tests: kya chalaya aur kya prove hua?

Command:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

**Result: BUILD SUCCESS — 24 tests passed, zero failures/errors.**

Suite breakdown:

| Test class | Tests | Coverage relevant to this work |
|---|---:|---|
| `AuthControllerTest` | 11 | Public registration/login, refresh cookie/rotation/reuse, invalid/missing/expired/tampered/legacy token, account/IP throttling, logout, logout-all, own-owner vs cross-owner access |
| `CustomerControllerTest` | 4 | Customer routes with real login-issued session token; CRUD/search and shop isolation |
| `BackendApplicationTests` | 1 | Application context boots under H2 test profile |
| `OwnerServiceTest` | 1 | Existing owner creation/auditing behavior |

Ek important test-fixture change: customer integration test pehle JWT service se directly token banata tha. Ab token ko `POST /api/auth/login` se leta hai, kyunki valid protected request ke liye JWT ke saath persisted active session bhi required hai. Isse test actual user flow verify karta hai, shortcut token nahi.

`git diff --check` bhi run hua; whitespace validation pass hui.

## 7. Learnings — senior engineer buddy notes

1. **JWT signed hota hai, encrypted nahi.** Claims ko token holder decode kar sakta hai. `sub` aur `sid` jaisi minimum identity/session data rakho; password, hash, secret ya unnecessary profile details JWT mein mat daalo.
2. **Short expiry helpful hai, logout ka replacement nahi.** Agar immediate logout/revocation requirement hai, server ko session state check karni padegi ya bounded revocation window clearly accept karna padega.
3. **Secret ko config file se hataana hi enough nahi.** Git history, clones, logs aur deployed environment mein old value reh sakti hai. Rotation and token invalidation operational steps hain.
4. **Rate limiting ek dimension par mat chhodo.** Per-account limit distributed guessing ke against help karti hai; per-IP limit ek source ke multi-account attempts ko constrain karti hai. Generic account error account enumeration risk kam karta hai.
5. **DB-backed limiter replicas ke beech consistent hota hai.** In-memory map restart par reset hoti hai aur multiple app replicas mein alag limits banati hai. DB-backed counters ka trade-off har login par DB reads/writes hain.
6. **Integration tests ko real contract exercise karna chahiye.** Direct token forge karna tests ko filter/session wiring se bypass kar sakta hai; login endpoint se token lena actual flow validate karta hai.
7. **Migration is part of feature delivery.** Entity aur test pass hona production table create hone ka proof nahi. Prod schema ko apply/verify karna release checklist ka hissa hai.

## 8. Abhi kya pending hai before production?

Code/tests mein reported auth issues address hue hain, but production rollout tabhi complete hoga jab:

1. **Fresh key generate/rotate** karke secret manager ya protected environment mein `SMART_RETAIL_JWT_SECRET` set ho. Old compromised key reuse nahi karni; old-key signed tokens ko reject karna hai.
2. **Production DB par auth schema apply** ho, especially `auth_session`, `auth_login_attempt_bucket`, aur `auth_refresh_token`. Is repository mein migration tool configured nahi hai; manual SQL file ko existing owner table ke saath verify karke apply karna hoga.
3. **Refresh cookie production settings** verify karo: `SMART_RETAIL_REFRESH_COOKIE_SECURE=true`, HTTPS, exact production origin, aur CORS `allowCredentials` enabled ho.
4. **HTTPS enforce** ho. Current API bearer token aur refresh cookie response flow use karti hai; token URL/query parameter mein kabhi mat bhejo.
5. **Proxy IP handling configure** ho. Rate limiter `HttpServletRequest.getRemoteAddr()` use karta hai; reverse proxy deployment mein only trusted proxy configuration se client IP determine karo. Arbitrary client-supplied forwarding headers blindly trust mat karo.
6. **Frontend refresh integration** complete karo: access-401 par `/api/auth/refresh` call, concurrent refresh deduplicate, original request once retry, aur refresh failure par login redirect.
7. **Refresh-row cleanup job** add karo: revoked/expired refresh records ko bounded schedule par delete karna hoga.
8. **Separate pre-existing configuration concern:** `backend/src/main/resources/application-dev.yml` mein database credentials hard-coded hain. Yeh auth patch ka scope nahi tha aur is pass mein file change nahi ki; un credentials ko rotate karke environment/secret storage mein move karna chahiye.

Also, tests/build ne tracked `backend/target/` generated reports/status files update kiye. Existing unrelated working-tree edits ko preserve kiya gaya; unhe revert ya overwrite nahi kiya.

## 9. Final status

Authentication flow ab **code-level par stronger and test-verified** hai: secret fallback removed, login attempts bounded, JWTs server-side revocable, refresh tokens rotating and theft-reuse detectable, logout meaningful, aur ownership checks preserved. **Production-secure declare karne se pehle key rotation, DB migration, HTTPS/CORS, frontend refresh wiring aur cleanup job operationally complete karna mandatory hai.**

---

# 10. Refresh Token ke saath ab puri authentication system kaise chalti hai

**Date:** 23 December 2026  
**Scope:** Refresh-token implementation ke baad complete owner journey — owner account creation, shop creation, login, access-token expiry, refresh, reuse detection, logout, aur logout-all.

## 10.1 Short simple picture

Login ke baad backend owner ko do cheezein deta hai:

| Credential | Meaning | Lifetime | Kahan rakha hai |
|---|---|---:|---|
| Access JWT | Protected APIs call karta hai | 15 minutes | Frontend memory/local application state |
| Refresh token | Expired access JWT replace karta hai | 7 days idle, 30 days absolute | HttpOnly cookie |

Backend database mein refresh token ka raw value nahi, uska SHA-256 hash store hota hai.

Ek login ek **auth session** banata hai. Is session ke saath access JWT ka `sid` aur refresh-token family connected hoti hai.

## 10.2 Naya shop owner kaise register hota hai

End point:

```text
POST /api/owners
```

Owner ko apna profile aur password API ko dena hota hai:

```text
firstName
lastName
email
phone
password
```

Pura flow:

```mermaid
sequenceDiagram
    actor Owner
    participant API as OwnerController
    participant Service as OwnerService
    participant BCrypt as BCryptPasswordEncoder
    participant DB as Owner table

    Owner->>API: POST /api/owners
    API->>Service: validated CreateOwnerRequest
    Service->>Service: email aur phone duplicate check
    Service->>BCrypt: raw password encode
    BCrypt-->>Service: salted password hash
    Service->>DB: owner save
    DB-->>Service: generated owner id
    Service-->>API: OwnerResponse
    API-->>Owner: 201 Created
```

Database owner row mein password ka original text nahi, BCrypt hash save hota hai.

Response mein:

- Password field nahi hota.
- Generated owner ID milta hai.
- Owner ko login page pe redirect karna chahiye.

## 10.3 Owner registration ke baad shop create hoti hai

Shop public operation nahi hai. Owner ko pehle login karke access JWT lena hota hai.

```text
POST /api/auth/login
POST /api/shops
```

Login ke baad owner shop details bhejta hai:

```text
shopName
description
address
```

Shop create flow:

```mermaid
sequenceDiagram
    actor Owner
    participant API as ShopController
    participant JWT as JwtAuthenticationFilter
    participant Session as AuthSession table
    participant Service as ShopService
    participant DB as Shop table

    Owner->>API: POST /api/shops + Bearer access JWT
    API->>JWT: Authorization header validate
    JWT->>JWT: signature aur 15-minute expiry check
    JWT->>Session: sid aur owner active hain?
    Session-->>JWT: session active
    JWT-->>API: authenticated owner principal
    API->>Service: ownerId aur shop request
    Service->>DB: shop persist
    DB-->>Service: saved shop
    Service-->>API: ShopResponse
    API-->>Owner: shop created
```

Important security rule:

- Client ko owner ID ko trust-source banana nahi chahiye.
- Actual owner identity authenticated JWT/principal se aati hai.
- Ek owner ke paas normally ek shop owner-scoped relationship hoti hai.

## 10.4 First successful login kya karta hai

End point:

```text
POST /api/auth/login
```

Request:

```json
{
  "email": "owner@example.com",
  "password": "StrongPassword123!"
}
```

Backend ka first login sequence:

```mermaid
sequenceDiagram
    actor Owner
    participant Login as Login API
    participant Limit as Login throttling
    participant Security as AuthenticationManager
    participant Session as AuthSession
    participant Refresh as RefreshTokenService
    participant DB as Database

    Owner->>Login: email/password
    Login->>Limit: IP aur account bucket check
    Limit->>DB: buckets read
    alt wrong credentials
        Login->>DB: failed counters increment
        Login-->>Owner: 401 or 429
    else valid credentials
        Login->>Security: BCrypt verify
        Security-->>Login: OwnerPrincipal
        Login->>Session: random sid aur 30-day session expiry
        Session->>DB: auth_session save
        Login->>Refresh: random 256-bit refresh token create
        Refresh->>DB: SHA-256 hash + family_id save
        Login-->>Owner: access JWT in JSON
        Login-->>Owner: refresh_token in HttpOnly cookie
    end
```

Login response:

```json
{
  "success": true,
  "message": "Login Successful",
  "data": {
    "accessToken": "<15-minute JWT>",
    "tokenType": "Bearer",
    "expiresInSeconds": 900,
    "owner": {
      "id": 1,
      "email": "owner@example.com"
    }
  }
}
```

Refresh token JSON mein nahi, browser cookie mein set hota hai:

```text
Set-Cookie:
  refresh_token=<random opaque token>
  HttpOnly
  SameSite=Strict
  Secure=true in production
  Path=/api/auth
  Max-Age=604800
```

Cookie browser JavaScript se readable nahi hoti, aur `/api/auth/refresh` ke through hi use hoti hai.

## 10.5 Normal protected API request

Frontend access JWT ko header mein bhejta hai:

```text
Authorization: Bearer <accessJwt>
```

Har protected request par backend check karta hai:

```mermaid
flowchart TD
    A[API request] --> B[Authorization header present?]
    B -->|No| X[401 unauthorized]
    B -->|Yes| C[JWT signature verify]
    C -->|Invalid| X
    C -->|Valid| D[JWT expiry check]
    D -->|Expired| R[401; frontend refresh]
    D -->|Valid| E[JWT se owner id + sid read]
    E --> F{auth_session active, same owner, not revoked, not expired?}
    F -->|No| X
    F -->|Yes| G[OwnerPrincipal set]
    G --> H[Owner/shop/customer authorization]
    H --> I[API result]
```

Access JWT:

- Sirf 15 minute valid.
- Signing secret se verify hota hai.
- `sub` owner ID rakhta hai.
- `sid` active login session ko represent karta hai.

JWT server ko identity ke saath session bhi dikhata hai. Sirf signature sahi hona enough nahi hai: session revoke ho chuki ho to token reject hota hai.

## 10.6 15-minute access-token expiry ke baad kya hota hai

Isko easy example se samjho:

```text
10:00 login
10:15 access JWT expire
Refresh token active hai
Frontend /api/auth/refresh call karta hai
Backend naya access JWT aur naya refresh token deta hai
Frontend original API call retry karta hai
```

Refresh sequence:

```mermaid
sequenceDiagram
    actor Owner
    participant Frontend
    participant API as Refresh API
    participant Refresh as RefreshTokenService
    participant DB as Auth tables

    Owner->>Frontend: protected action
    Frontend->>API: request with expired access JWT
    API-->>Frontend: 401
    Frontend->>API: POST /api/auth/refresh + refresh cookie
    API->>Refresh: cookie token hash
    Refresh->>DB: token hash, session aur family lookup
    Refresh->>Refresh: expiry + revoked state validate
    Refresh->>DB: old refresh token revoked
    Refresh->>DB: replacement refresh token hash save
    Refresh-->>API: new access identity
    API-->>Frontend: new 15-minute access JWT
    API-->>Frontend: replacement HttpOnly cookie
    Frontend->>API: original request with new access JWT
    API-->>Frontend: protected response
```

Successful refresh par:

1. Purana refresh token revoke hota hai.
2. Naya random refresh token issue hota hai.
3. Wahi refresh-token family retain hoti hai.
4. Wahi auth session retain hoti hai.
5. Naya access JWT issue hota hai.
6. Naya refresh cookie browser ko milti hai.

## 10.7 7-day aur 30-day expiry ka exact difference

Example:

| Time | User activity | Result |
|---|---|---|
| Day 1 login | Refresh token A | Session start |
| Day 3 refresh | Token B issued | Idle timer reset |
| Day 8 without refresh | Latest token expired | Login dobara required |
| Day 20 refresh repeated | Naya token | Absolute 30-day session still active |
| Day 31 | Still repeatedly refreshed | Absolute expiry cross; login required |

**7-day idle expiry** ka matlab:

- Latest refresh token ko 7 din tak use nahi kiya.
- Browser ko login dobara karna padega.

**30-day absolute expiry** ka matlab:

- Refreshes chalti rahein, phir bhi ek login session maximum 30 days.
- 30 days ke baad login dobara required.

Jo test profile mein values exist hain, default:

```text
Access JWT: 15 minutes
Refresh idle lifetime: 7 days
Refresh absolute lifetime: 30 days
```

## 10.8 Stolen refresh token reuse detection

Refresh-token rotation ek theft-defense feature hai.

Normal:

```text
Token A active
        |
        | refresh
        v
Token A revoked
Token B issued
```

If attacker ne Token A copy kiya aur normal owner ke baad ya pehle use kiya:

```text
Token A used again
        |
        v
Backend sees: replaced_by_token_id exists
        |
        v
Family revoke
Session revoke
Access JWT reject
Login required
```

Database ke hisaab se:

- `replaced_by_token_id` batata hai Token A already replace hua tha.
- `revoked_at` batata hai Token A inactive hai.
- `family_id` batata hai kaunsa complete login chain revoke karna hai.
- `auth_session.revoked_at` set hota hai.
- Existing access JWT bhi ab session check ki wajah se reject hota hai.

Ek trade-off hai: agar browser ne delayed/concurrent refresh requests bheji aur use nahi kiya, purana token ko reuse samjha ja sakta hai aur session logout ho sakta hai. Isliye frontend ko concurrent refresh deduplicate karna chahiye.

## 10.9 Logout current device

End point:

```text
POST /api/auth/logout
Authorization: Bearer <accessJwt>
```

Backend:

1. Access JWT se owner ID aur `sid` padhta hai.
2. `sid` owner se match karta hai.
3. `auth_session.revoked_at` set karta hai.
4. Us session ke sab refresh-token records revoke karta hai.
5. `refresh_token` cookie ko expire karta hai.

`/logout` ke baad:

- Abhi valid access JWT bhi protected API par reject hoga.
- Refresh cookie/browser value remove hoga.
- Refresh API purane token ko rejected karegi.
- Doosre devices ke sessions unaffected rahenge.

## 10.10 Logout-all across devices

End point:

```text
POST /api/auth/logout-all
Authorization: Bearer <accessJwt>
```

Backend owner ID se:

1. Us owner ki sab non-revoked sessions revoke karta hai.
2. Us owner ke sab non-revoked refresh-token records revoke karta hai.
3. Current response ki refresh cookie expire karta hai.

Browser side devices ke local storage/cookies par immediate deletion ho sakta hai, lekin server-side state already sab owner sessions reject kar rahi hai.

## 10.11 Invalid refresh par final behavior

Invalid refresh cases:

- Cookie missing
- Random/unknown token
- Token hash match nahi hua
- Token revoked
- Token idle-expired
- 30-day absolute-expired
- Auth session revoked
- Auth session owner mismatch

Sab cases mein backend:

- HTTP 401 return karta hai.
- Refresh cookie clear karta hai.
- Frontend ko login pe redirect karna chahiye.

## 10.12 Abhi frontend contract kya hai

Frontend ko `401` receive hone par:

```text
1. Original API request ko pause karo
2. POST /api/auth/refresh call karo
3. Refresh success: naya access JWT save karo
4. Original request exactly once retry karo
5. Concurrent 401 requests ko ek refresh promise mein merge karo
6. Refresh fail: access JWT clear karo, cookie state clear karo, login page dikhao
```

Frontend refresh call browser credentials/cookies ke saath send karega. Production CORS ko exact frontend origin allow karna hoga aur credentials allow karni hongi.

## 10.13 Production deployment checklist

Refresh implementation code/test complete hai, par release se pehle:

1. `SMART_RETAIL_JWT_SECRET` production mein strong random secret set hona chahiye.
2. `SMART_RETAIL_REFRESH_EXPIRATION_MS` aur absolute expiry environment values decide hona chahiye.
3. `SMART_RETAIL_REFRESH_COOKIE_SECURE=true` production/HTTPS ke liye set hona chahiye.
4. `auth_refresh_token` production migration apply karni hogi.
5. HTTPS enforce honi chahiye.
6. CORS exact frontend origin ke saath credentials allow karna hoga.
7. Expired/revoked refresh rows ke cleanup job ko schedule karna hoga.
8. Frontend refresh deduplication aur retry loop implement karna hoga.
9. Development database credentials ko environment/secret storage mein move karna hoga.

## 10.14 Verification status

27 December 2026 ko run ki hui clean backend suite:

- **24 tests passed**
- **0 failures**
- **0 errors**
- **BUILD SUCCESS**

Auth test suite mein refresh cookie, successful rotation, old-token reuse, aur logout ke baad refresh invalidation cover hua hai.

## 10.15 Simple final summary

Naya owner account banaata hai → shop protected access ke baad create karta hai → login karta hai → access JWT 15 minutes use hota hai → expiry par refresh cookie se naya access JWT milta hai → refresh token rotate hota hai → reuse detect hone par pura login session revoke hota hai → logout current session ya logout-all sab sessions revoke karta hai.

## 10.16 Backend authentication ke baad ki final hardening

27 December 2026 ko authentication ke remaining backend items ko bhi complete kiya gaya:

- JWT secret ab sirf Base64-encoded minimum 32-byte key accept karta hai; missing, plain/weak aur malformed key startup par reject hoti hai.
- Root ignored `.env` mein local environment variables configure kiye gaye aur duplicate `backend/.env` remove kiya gaya.
- MySQL username/password aur database URL source config se hata kar environment variables mein move kiye gaye.
- Production profile MySQL settings ko environment variables aur `ddl-auto=validate` ke saath configure karta hai.
- Refresh aur auth-session rows ke liye scheduled cleanup added hai.
- API CORS allowed origins ko environment se configure kiya gaya hai; credentials allowed hain aur `/api/**` paths par cookie/cross-origin support configured hai.
- Reverse proxy ke liye forward-header strategy environment-controlled hai; default `none` hai aur trusted proxy setup mein framework mode set karna hoga.
- Test suite ab 32 tests ke saath passing hai.

## 10.17 Category vertical slice

27 December 2026 ko authentication ke baad Category module implement hua:

- Shop-scoped category create/list/detail/update/delete endpoints.
- Category name trim/whitespace/case normalization.
- One shop ke andar duplicate normalized names reject.
- Same category name different shops mein allowed.
- Database unique constraint `(shop_id, normalized_name)`.
- Cross-owner shop/category access blocked.
- Category CRUD ke liye 7 focused integration tests.
- Clean full backend suite ab **32 tests** ke saath passing.

## 10.18 Product and inventory vertical slice

28 December 2026 ko Category ke baad Product module implement hua:

- Authenticated, shop-scoped product create/get/list/update/delete APIs.
- Product name search, same-shop category filter, and pagination.
- Product price/quantity validation and normalized display names.
- Database composite foreign key ensures a product's category belongs to its shop.
- Stock changes use pessimistic locking; insufficient reductions are rejected rather than allowing negative stock.
- Quantity transitions maintain `ACTIVE`/`OUT_OF_STOCK`; `DISCONTINUED` remains discontinued through replenishment and can be explicitly reactivated only when stock exists.
- Product references block category deletion.
- Manual production schema migration added as `V3__product_inventory_tables.sql`.
- Product integration coverage: 8 tests; full backend suite: 32 tests, passing.

Next backend feature is atomic Billing/checkout. Product hard-delete protection against bill history must be added alongside Billing because bill tables do not exist yet.
