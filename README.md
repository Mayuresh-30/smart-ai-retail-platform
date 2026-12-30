# Smart AI Retail Platform

Spring Boot modular-monolith backend for a shop-owner retail platform. Version 1 covers owner authentication, one shop per owner, saved customers, category/product inventory, billing, bill history, and dashboard analytics.

## Current Backend Status

Implemented:

- Owner registration and profile APIs
- BCrypt password hashing
- JWT login with short-lived access tokens
- HttpOnly rotating refresh tokens
- Login throttling by account and source IP
- Revocable auth sessions
- Logout and logout-all
- Owner/shop/customer authorization boundaries
- Customer create/list/search/update/activate/deactivate APIs
- Shop-scoped category create/list/detail/update/delete APIs
- Database and application normalized category-name uniqueness
- Shop-scoped product CRUD, name search, category filtering, and pagination
- Product stock/status lifecycle with locked, non-negative stock reductions
- Category deletion blocked while products reference it
- Cash-only billing with saved-customer or walk-in checkout
- Atomic bill persistence and stock reduction; immutable sale-time line snapshots
- Product deletion blocked when bill items reference it
- Shop-scoped bill history with pagination, bill-number/customer/date filters, and snapshot detail
- Shop-scoped dashboard analytics for daily sales, customer visits, inventory, top sellers, and recent bills

Backend tests: 46 passing.

Billing implementation walkthrough: [docs/Billing_Module_Guide_Hinglish.md](docs/Billing_Module_Guide_Hinglish.md).
Dashboard implementation walkthrough: [docs/Dashboard_Module_Guide_Hinglish.md](docs/Dashboard_Module_Guide_Hinglish.md).
End-to-end Postman API test runbook: [test_manual.md](test_manual.md).

Not implemented yet:

- Frontend

## Local Setup

### 1. Configure MySQL

Create the development database:

```sql
CREATE DATABASE smartRetaildb;
```

The repository's ignored root `.env` file is loaded by Spring because [application.yml](backend/src/main/resources/application.yml) imports `optional:file:.env`.

Existing root `.env` variables:

```text
SMART_RETAIL_DB_URL
SMART_RETAIL_DB_USERNAME
SMART_RETAIL_DB_PASSWORD
SMART_RETAIL_JWT_SECRET
SMART_RETAIL_JWT_EXPIRATION_MS
SMART_RETAIL_REFRESH_EXPIRATION_MS
SMART_RETAIL_REFRESH_ABSOLUTE_EXPIRATION_MS
SMART_RETAIL_REFRESH_COOKIE_SECURE
SMART_RETAIL_LOGIN_MAX_ATTEMPTS_ACCOUNT
SMART_RETAIL_LOGIN_MAX_ATTEMPTS_IP
SMART_RETAIL_LOGIN_WINDOW_MS
SMART_RETAIL_AUTH_CLEANUP_INTERVAL_MS
SMART_RETAIL_CORS_ALLOWED_ORIGINS
SMART_RETAIL_FORWARD_HEADERS_STRATEGY
SMART_RETAIL_BUSINESS_TIME_ZONE
```

### 2. Run the backend tests

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

### 3. Run the backend

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml spring-boot:run
```

---

# SPECIAL ATTENTION REQUIRED

The following items cannot be completed safely in code with unknown deployment credentials or infrastructure values.

## 1. Production JWT key rotation

The previously used JWT signing key must be treated as compromised.

Manually set this variable in the production environment or secret manager:

```text
SMART_RETAIL_JWT_SECRET=<new Base64-encoded 32-byte-or-longer secret>
```

Do not use the test-profile key, a plain short password, or the old exposed key in production.

Generate a fresh Base64 secret on Windows PowerShell:

```powershell
$bytes = New-Object byte[] 32
$rng = New-Object Security.Cryptography.RNGCryptoServiceProvider
$rng.GetBytes($bytes)
$rng.Dispose()
[Convert]::ToBase64String($bytes)
```

Keep the generated value in a secret manager. Do not commit or share it.

After rotation:

- Invalidate old access and refresh sessions.
- Redeploy the backend with the new key.
- Verify old-key tokens return 401.
- Use separate keys for development, test, staging, and production.

## 2. Production database credentials

Manually set these in the production environment or secret manager:

```text
SMART_RETAIL_DB_URL=<MySQL JDBC URL>
SMART_RETAIL_DB_USERNAME=<database username>
SMART_RETAIL_DB_PASSWORD=<database password>
SPRING_PROFILES_ACTIVE=prod
```

Do not commit the production password.

## 3. Apply authentication database migration

Before production start, apply:

[backend/src/main/resources/db/manual/V1__auth_security_tables.sql](backend/src/main/resources/db/manual/V1__auth_security_tables.sql)

This creates:

- `auth_session`
- `auth_login_attempt_bucket`
- `auth_refresh_token`

Apply it against the existing `owner` table. Production JPA mode is `validate`, so startup will fail instead of silently creating or changing the schema.

When deploying the Category module, also apply:

[backend/src/main/resources/db/manual/V2__category_table.sql](backend/src/main/resources/db/manual/V2__category_table.sql)

This creates the shop-scoped category table and `(shop_id, normalized_name)` uniqueness constraint.

When deploying Product and inventory, apply:

[backend/src/main/resources/db/manual/V3__product_inventory_tables.sql](backend/src/main/resources/db/manual/V3__product_inventory_tables.sql)

Apply manual schema scripts in version order against the existing owner/shop tables. V3 adds the product table, stock/status checks and indexes, and a composite foreign key that ensures a product's category belongs to its shop. Production JPA mode is `validate`; it does not create missing tables.

For Billing, apply [backend/src/main/resources/db/manual/V4__billing_tables.sql](backend/src/main/resources/db/manual/V4__billing_tables.sql) after inspecting the current schema. It adds bill headers and item snapshots with constraints and indexes. The manual scripts are not intended to be blindly rerun; production JPA mode validates but does not create missing tables.

## 4. Enable secure refresh cookies

Manually set in production:

```text
SMART_RETAIL_REFRESH_COOKIE_SECURE=true
```

The backend uses:

- `HttpOnly`
- `SameSite=Strict`
- `/api/auth` cookie path
- 7-day idle refresh expiry
- 30-day absolute refresh expiry

The production frontend and backend must use HTTPS.

## 5. Configure production CORS

Manually set the exact frontend origin, without a wildcard:

```text
SMART_RETAIL_CORS_ALLOWED_ORIGINS=https://app.example.com
```

Multiple origins are comma-separated. Credentials and cross-origin refresh cookies will only work for an explicitly configured origin.

## 6. Configure trusted reverse proxy headers

The login limiter identifies the source with `HttpServletRequest.getRemoteAddr()`.

Only configure this behind a trusted proxy:

```text
SMART_RETAIL_FORWARD_HEADERS_STRATEGY=framework
```

Keep `none` if the backend is directly exposed or the proxy setup is not trusted. Do not trust arbitrary `X-Forwarded-*` headers from clients.

## 7. Rotate the local MySQL password

If the local MySQL password has changed, update:

```text
SMART_RETAIL_DB_PASSWORD=<your local MySQL password>
```

The root `.env` file is ignored by Git. Do not remove or weaken the `.env` ignore rule.

## 8. Frontend refresh integration

Before the frontend is connected:

- Store access tokens only in frontend memory/state.
- On 401, call `POST /api/auth/refresh` with credentials enabled.
- Deduplicate concurrent refresh calls.
- Retry the original request once after refresh.
- Clear authentication and redirect to login if refresh fails.
- Send the refresh cookie automatically; never expose it in JSON or JavaScript.

## 9. Production token and cleanup operations

Before release:

- Schedule or verify auth cleanup execution.
- Monitor login throttling and refresh reuse events.
- Review database indexes and cleanup volume.
- Implement a secret rotation procedure for the JWT key.
- Configure HTTPS, logging redaction, and deployment health checks.

---

# Recommended Next Step

Connect the frontend to the completed shop-scoped backend workflows.

Billing is now implemented at `POST /api/shops/{shopId}/bills`. Checkout is CASH-only, supports an optional active saved customer or walk-in, calculates totals from server-side prices, snapshots product names/prices, and persists the bill with stock reduction atomically. Bill number is formatted from its generated ID as `BILL-00000142`; no separate counter is used. Money uses `BigDecimal` with two decimal places; product prices include GST and V1 adds no tax, discount, or extra charge. UPI is deferred.

Bill history is available at `GET /api/shops/{shopId}/bills` and `GET /api/shops/{shopId}/bills/{billId}`. Dashboard analytics are available at `GET /api/shops/{shopId}/dashboard`; the business timezone defaults to `Asia/Kolkata` and can be set with `SMART_RETAIL_BUSINESS_TIME_ZONE`.
