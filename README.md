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

Backend tests: 17 passing.

Not implemented yet:

- Category module
- Product and inventory module
- Billing and stock checkout
- Bill history
- Dashboard analytics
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

# Recommended Next Backend Step

Implement the **Category vertical slice** before Product and Inventory.

## Category API plan

### 1. Domain entity

Create `category` package files:

- `entity/Category.java`
- `dto/CategoryRequest.java`
- `dto/UpdateCategoryRequest.java`
- `dto/CategoryResponse.java`
- `mapper/CategoryMapper.java`
- `repository/CategoryRepository.java`
- `service/CategoryService.java`
- `service/impl/CategoryServiceImpl.java`
- `controller/CategoryController.java`

`Category` fields:

- `id`
- `shop`
- `name`
- inherited `createdAt` and `updatedAt`

Rules:

- Category name is trimmed and normalized for comparisons.
- Category names are unique within one shop.
- Category names may repeat across different shops.
- A category in use by products cannot be deleted.
- The name cannot be blank.

### 2. REST contract

Use shop-scoped routes:

```text
POST   /api/shops/{shopId}/categories
GET    /api/shops/{shopId}/categories
GET    /api/shops/{shopId}/categories/{categoryId}
PUT    /api/shops/{shopId}/categories/{categoryId}
DELETE /api/shops/{shopId}/categories/{categoryId}
```

Suggested request:

```json
{
  "name": "Dairy"
}
```

Suggested response:

```json
{
  "id": 1,
  "name": "Dairy",
  "createdAt": "...",
  "updatedAt": "..."
}
```

### 3. Authorization

The controller must:

1. Read the authenticated owner principal.
2. Confirm the path shop belongs to that owner.
3. Confirm every category belongs to that same shop.
4. Delegate only after ownership is established.

Cross-owner shop/category access must not expose another owner's category.

### 4. Exceptions

Map:

- Validation failure -> 400
- Missing/wrong-shop category -> 404
- Duplicate name -> 409
- Category in use -> 409

Use category-specific exceptions or shared conflict/not-found exceptions consistently.

### 5. Persistence

Add a unique database constraint for `(shop_id, normalized_name)` rather than relying only on application checks.

Repository operations:

- Shop-scoped category lookup
- Shop-scoped existence check for normalized name
- Paginated shop-scoped category list
- Product-reference check before delete

### 6. Tests

Add focused MockMvc integration tests for:

- Create category
- Duplicate category name in the same shop
- Same name allowed in another shop
- Cross-owner create/get/update/delete denied
- Paginated list scoped to the owner's shop
- Get/update/delete unknown category
- Delete category without products
- Delete category with products rejected

The category tests should use the real login-issued session token, H2 test profile, and transaction rollback.

### 7. Verification

Run:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

Exit criteria:

- All category endpoints are authenticated and shop-scoped.
- Duplicate names are protected by both service logic and database constraint.
- Category deletion cannot leave orphaned product references.
- Existing owner/shop/customer/authentication tests remain passing.
