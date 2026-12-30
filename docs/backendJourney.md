# Backend Journey

This document records what exists in the backend today, how its pieces work together, and the next work needed to reach the Version 1 retail platform. The project is intended to be a Spring Boot modular monolith: one deployable application with business features organized into modules.

## 1. Version 1 goal

Version 1 is for a shop owner to manage one shop, its products, categories, and saved customers; create bills; update stock after sales; and review sales and bill history. Saved customer management remains part of Version 1. Billing should support both a saved customer and a walk-in bill, as described in the business requirements.

The backend currently provides owner registration/profile, shop, customer, category, product/inventory, authentication, cash-only checkout, shop-scoped bill history, and dashboard analytics APIs. Frontend flows are not implemented yet.

## 2. What is built today

### Application and shared infrastructure

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/BackendApplication.java` | Spring Boot entry point; starts the backend application. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/config/JpaConfig.java` | Enables Spring Data JPA auditing for entity timestamps. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/config/SecurityConfig.java` | Configures BCrypt, stateless sessions, public registration/login routes, authenticated protected routes, and the JWT filter. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/shared/BaseEntity.java` | Shared ID, `createdAt`, and `updatedAt` fields inherited by entities. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/response/ApiResponse.java` | Common API response envelope: success flag, message, data, and timestamp. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/GlobalExceptionHandler.java` | Maps missing resources to 404, duplicate/conflicting states to 409, validation failures to 400, bad credentials to 401, and in-controller authorization failures to 403 using the common API response envelope. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/ResourceNotFoundException.java` | General missing-resource exception. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/ResourceAlreadyExistsException.java` | General duplicate/conflict exception. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/ShopNotFoundException.java` | Shop-specific missing-resource exception. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/CustomerNotFoundException.java` | Customer-specific missing-resource exception. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/CustomerAlreadyExistException.java` | Customer duplicate exception type. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/CustomerAlreadyActiveException.java` | Signals an attempt to activate an already active customer. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/exception/CustomerAlreadyInactiveException.java` | Signals an attempt to deactivate an already inactive customer. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/common/test/TestController.java` | Temporary endpoint for checking not-found exception handling; remove or replace with proper API documentation/health checks before production. |

### Owner module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/controller/OwnerController.java` | REST endpoints to create, get, and update owners under `/api/owners`. Validates request bodies and wraps responses. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/service/OwnerService.java` | Owner use-case contract. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/service/impl/OwnerServiceImpl.java` | Implements owner creation, lookup, and update; checks duplicate email/phone and hashes the password. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/repository/OwnerRepository.java` | JPA persistence and email/phone existence queries. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/entity/Owner.java` | Owner database entity, including identity, contact details, encoded password, and one-to-one shop relationship. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/mapper/OwnerMapper.java` | MapStruct conversions between owner entities and request/response DTOs. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/dto/CreateOwnerRequest.java` | Validated input for owner creation. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/dto/UpdateOwnerRequest.java` | Validated editable owner fields. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/owner/dto/OwnerResponse.java` | Public owner response shape. |

Owner creation (`POST /api/owners`) is public registration. Owner read/update routes require a JWT and verify the path owner ID matches the authenticated owner.

### Shop module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/controller/ShopController.java` | REST endpoints to create, fetch, and update a shop at `/api/owners/{ownerId}/shop`; each verifies the authenticated owner matches the path owner. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/service/ShopService.java` | Shop use-case contract. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/service/impl/ShopServiceImpl.java` | Finds the owner, enforces one shop per owner, and implements shop create/read/update. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/repository/ShopRepository.java` | JPA persistence and queries by owner. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/entity/Shop.java` | Shop entity; its unique owner foreign key enforces one shop per owner. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/mapper/ShopMapper.java` | MapStruct conversions between shop entities and DTOs. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/dto/CreateShopRequest.java` | Validated input to create a shop. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/dto/UpdateShopRequest.java` | Validated editable shop fields. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/dto/ShopResponse.java` | Shop response, including owner summary and timestamps. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/dto/OwnerSummaryResponse.java` | Owner details embedded in a shop response. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/shop/service/ShopService.java` | Includes the shop ownership check used by shop-scoped customer routes. |

### Customer module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/entity/Customer.java` | Saved customer entity belonging to a shop; includes name, phone, and active status. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/controller/CustomerController.java` | JWT-protected, shop-scoped API for customer create, get, paginated list/search, update, activate, and deactivate operations under `/api/shops/{shopId}/customers`. It verifies the shop belongs to the authenticated owner before delegating. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/service/CustomerService.java` | Declares customer create, get, paginated list, search, update, activate, and deactivate operations. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/service/impl/CustomerServiceImpl.java` | Implements those operations, scopes reads to a shop, and uses active/inactive status rather than deleting customers. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/repository/CustomerRepository.java` | JPA persistence, shop-scoped lookups and paging, and search by customer name or phone. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/mapper/CustomerMapper.java` | MapStruct conversions and update mapping for customer DTOs. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/dto/CustomerRequest.java` | Validated input for creating a saved customer. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/dto/CustomerUpdateRequest.java` | Validated input for editing customer details. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/customer/dto/CustomerResponse.java` | Customer data returned by customer use cases. |

### Product and inventory module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/entity/Product.java` and `ProductStatus.java` | Persist product details, shop/category ownership, price, quantity, and `ACTIVE`/`OUT_OF_STOCK`/`DISCONTINUED` state. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/controller/ProductController.java` | Authenticated shop-scoped product create/get/list/search/filter/update/delete and stock/status routes. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/service/ProductService.java` and `service/impl/ProductServiceImpl.java` | Apply product rules, validate same-shop categories through the Category service, maintain availability status, and lock stock before sales reductions. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/repository/ProductRepository.java` | Shop-scoped product lookup, paginated search/filter, category-use checks, and pessimistic stock locking. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/mapper/ProductMapper.java` | Map product requests and entities to safe response DTOs. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/dto/` | Validated create/update/stock/status requests and product response shape. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/exception/` | Product not-found and business-conflict errors mapped by the global handler. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/product/service/impl/ProductCategoryUsageChecker.java` | Implements the Category module's usage-check boundary so a category in use cannot be deleted. |

### Billing module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/controller/BillingController.java` | Authenticated checkout, paginated history, and detail routes under `/api/shops/{shopId}/bills`; verifies that the shop belongs to the current owner. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/service/impl/BillingServiceImpl.java` | Creates atomic checkout transactions and applies shop-scoped history filters, stable pagination, and snapshot-based detail reads. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/entity/` | Bill and bill-item entities; V1 records completed `CASH`/`PAID` sales and line snapshots. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/dto/` | Checkout input, history filter, compact summary, and detail response DTOs; checkout input contains IDs and quantities, not client prices or totals. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/repository/BillRepository.java` | Shop-scoped list/detail queries; customer/date predicates and a count query support pagination without loading line items in list results. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/mapper/BillMapper.java` | Maps bill responses and formats the generated database ID as `BILL-%08d`. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/service/impl/BillingProductHistoryChecker.java` | Implements Product's history-check boundary so products referenced by bill items cannot be deleted. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/billing/controller/BillingControllerTest.java` | H2-backed tests for checkout, history filters/pagination, snapshot detail, cross-shop isolation, rollback, and product-delete protection. |
| `docs/Billing_Module_Guide_Hinglish.md` | End-to-end Hinglish guide to billing structure, API, transactions, money rules, Postman samples, migration, tests, and remaining work. |

### Dashboard/analytics module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/controller/DashboardController.java` | Authenticated `GET /api/shops/{shopId}/dashboard`; verifies shop ownership before returning metrics. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/service/impl/DashboardServiceImpl.java` | Calculates the configured business-day window and composes billing and inventory projections into one response. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/dto/DashboardResponse.java` | Dashboard response contract for sales, customers, inventory, top sellers, and recent bills. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/config/BusinessTimeConfiguration.java` | Provides a shared `Clock` using `SMART_RETAIL_BUSINESS_TIME_ZONE` (default `Asia/Kolkata`). |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/analytics/controller/DashboardControllerTest.java` | H2-backed tests for metric definitions, business-day boundaries, empty shops, and cross-owner access. |
| `docs/Dashboard_Module_Guide_Hinglish.md` | Dashboard API, metric rules, module boundaries, implementation flow, and validation. |

### Authentication module

| File | Purpose |
|---|---|
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/controller/AuthController.java` | Public login/refresh endpoints and authenticated logout/logout-all endpoints. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/dto/LoginRequest.java` | Validated email/password login input. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/dto/LoginResponse.java` | Access token, token type, expiry seconds, and safe owner response. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/principal/OwnerPrincipal.java` | Authenticated principal carrying the internal owner ID and email, with no application roles in the single-owner-role Version 1 design. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/AuthService.java` | Authenticates credentials through Spring Security, creates revocable sessions, issues refresh credentials, and handles logout. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/JwtTokenService.java` | Signs and verifies short-lived JWTs; subject is the internal owner ID and `sid` identifies its server-side session. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/entity/AuthSession.java`, `AuthRefreshToken.java`, and their repositories | Persist session/refresh expiry and revocation state for logout, rotation, reuse detection, and bearer-token validation. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/LoginRateLimitService.java` | Applies database-backed account and IP login attempt limits and removes expired counters. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/OwnerUserDetailsService.java` | Loads owner credentials by email for login and resolves an owner ID from a verified token. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/service/OwnerAuthorizationService.java` | Rejects owner routes whose owner ID differs from the authenticated owner. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/security/JwtAuthenticationFilter.java` | Reads bearer tokens, verifies signature/expiry and active session state, loads the owner principal, and sets Spring Security's request authentication. Invalid/expired/revoked tokens receive 401. |
| `backend/src/main/java/com/smart_ai_retail_platform/backend/auth/security/ApiSecurityErrorHandler.java` | Returns consistent `ApiResponse` JSON for filter-chain 401 authentication failures and 403 authorization failures. |

### Configuration and tests

| File | Purpose |
|---|---|
| `backend/src/main/resources/application.yml` | Names the application, activates the `dev` profile by default, requires `SMART_RETAIL_JWT_SECRET`, and reads optional `SMART_RETAIL_JWT_EXPIRATION_MS` (default 900000 ms). |
| `backend/src/main/resources/application-dev.yml` | Local MySQL and JPA development settings. Keep credentials out of committed configuration and load them from environment variables. |
| `backend/src/main/resources/application-test.yml` | H2 in-memory database settings for tests. |
| `backend/src/main/resources/application-prod.yml` | Production profile configuration; review and complete its environment-specific settings before deployment. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/BackendApplicationTests.java` | Basic application context loading test using the H2 `test` profile, so it does not require local MySQL. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/customer/controller/CustomerControllerTest.java` | H2-backed MockMvc integration tests for customer create, list/search pagination, get, update, activate/deactivate, validation errors, missing resources, and shop scoping. Test data rolls back after each test. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/product/controller/ProductControllerTest.java` | H2-backed integration tests for product CRUD, search/filter/pagination, ownership and category boundaries, validation, stock/status transitions, overselling protection, and category deletion guards. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/auth/controller/AuthControllerTest.java` | H2-backed integration tests for registration, login throttling, logout/revocation, invalid credentials, absent/invalid/expired/tampered tokens, own-resource access, and cross-owner denial. |
| `backend/src/test/java/com/smart_ai_retail_platform/backend/owner/service/OwnerServiceTest.java` | Spring integration test that checks owner audit timestamps on creation. |

## 3. How the current request flow works

For registration and login, the implemented flow is:

1. `POST /api/owners` validates registration data and delegates to `OwnerService`, which normalizes the email and stores the password with BCrypt.
2. `POST /api/auth/login` authenticates the email/password through Spring Security's provider, applies per-account and per-IP throttling, creates a server-side session, returns a signed 15-minute JWT, and sets an HttpOnly refresh cookie. The JWT subject is the internal owner database ID, and its session ID is checked on protected requests; it contains no password or sensitive profile data.
3. Protected requests send `Authorization: Bearer <token>`. The JWT filter verifies its signature, expiry, and active session, reloads the owner, and sets an `OwnerPrincipal` for the request.
4. `POST /api/auth/refresh` rotates the HttpOnly refresh credential and issues a new access JWT. `POST /api/auth/logout` revokes the current session and its refresh records; `POST /api/auth/logout-all` revokes all sessions and refresh records for that owner.

For protected owner, shop, and customer operations, the request flow is:

1. A REST controller receives a request and validates its DTO with Bean Validation.
2. The controller calls a service interface; the service implementation applies business rules inside a transaction.
3. The service uses a repository to load or save JPA entities.
4. A MapStruct mapper converts request DTOs into entities and entities into response DTOs.
5. The controller returns an `ApiResponse` with an appropriate HTTP status.
6. Exceptions are intended to be converted into consistent error responses by `GlobalExceptionHandler`.

Owner/shop routes check the path owner ID against the verified principal. Customer routes are rooted at `/api/shops/{shopId}/customers`; before service calls, the controller asks `ShopService` to confirm the shop belongs to that principal. A mismatch on owner routes returns 403; a shop not owned by the principal returns 404. Customer list/search is paginated and supports `query` for name/phone. Activate/deactivate are state changes rather than hard deletion. Authentication and customer API tests use MockMvc and H2.

The application does not keep an HTTP session, but it does persist revocable authentication-session records. Access tokens expire after 15 minutes by default. Set `SMART_RETAIL_JWT_SECRET` to a new Base64-encoded cryptographically random key of at least 32 bytes before starting the app; the application has no committed fallback. Because the previous key was committed, rotate it in every environment and reject tokens signed with it. For a manually managed production database, verify its current schema and apply the needed scripts in order: V1 auth tables, V2 category, V3 product/inventory, then V4 billing. Production JPA mode validates schema and will not create or update these tables. The test-profile key must never be used outside tests.

## 4. Current domain relationships

- An `Owner` has at most one `Shop`; the shop owns the relationship through a unique `owner_id` foreign key.
- A `Shop` has many `Customer` records; each customer has a required `shop_id`.
- A `Shop` has many `Category` and `Product` records. Every product's database foreign key requires its category to belong to the same shop.
- A `Product` stores a decimal selling price, non-negative quantity, and availability status. Stock reductions take a pessimistic row lock and reject insufficient stock.
- `Owner`, `Shop`, and `Customer` inherit generated ID and audit timestamp fields from `BaseEntity`.
- Owner passwords are encoded with BCrypt before persistence.
- A signed JWT identifies the owner by the current internal database ID. A later public UUID/ULID identifier is still deferred until after Phase 7 in the build plan.

Checkout supports CASH only, with an optional active saved customer or walk-in. Server-side product prices determine totals; bill lines snapshot product name and price, and stock reduction plus bill persistence share one transaction. Bill number is formatted from the generated ID (`BILL-00000142`), not stored as a separate counter. `BigDecimal` uses two decimal places; product prices include GST and V1 adds no tax, discount, or fee. Bill history provides a compact paginated list and a complete snapshot-based detail view. The dashboard composes read-only billing and inventory projections. UPI and cancellation are deferred.

## 5. What to build next

Recommended sequence, preserving the modular monolith boundaries:

1. **Connect the frontend:** build the responsive owner workflow against the completed backend APIs after their request/response contracts are defined.

AI recommendations and forecasting are later roadmap work, not a prerequisite for the Version 1 retail workflow.

## 6. Current activity checkpoint

- **Customer API slice completed:** added shop-scoped customer HTTP routes for create, get, paginated list/search, update, activate, and deactivate.
- **Error responses completed:** the global handler maps missing resources to 404, duplicate/conflicting customer states to 409, and request validation failures to 400.
- **Customer API tests completed:** MockMvc integration tests use the H2 `test` profile and verify the customer lifecycle, pagination/search, validation, missing resources, and shop isolation.
- **Test isolation improved:** the application context smoke test now also uses the H2 `test` profile; the full suite no longer depends on local MySQL availability.
- **Authentication phase completed:** owner registration uses BCrypt; login at `/api/auth/login` issues a 15-minute signed bearer token plus a rotating HttpOnly refresh cookie; protected owner/shop/customer routes enforce owner/shop boundaries. Authentication and existing API coverage passes.
- **Category API slice completed:** category create/list/detail/update/delete routes are shop-scoped and authenticated; names are trimmed, whitespace/case normalized, unique within a shop, and unique at the database constraint level. The category test slice has 7 passing integration tests.
- **Product and inventory API slice completed:** shop-scoped product CRUD, name search, category filtering, and pagination are implemented. Product categories must belong to the same shop; prices and quantities are validated; stock/status transitions are consistent; stock reductions use pessimistic locking and reject overselling. Product use now blocks category deletion. The product test slice has 8 passing integration tests.
- **Billing and checkout slice completed:** authenticated shop-scoped checkout supports CASH only, an optional active saved customer or walk-in, server-calculated totals, immutable line snapshots, ordered stock locking/reduction, and atomic persistence. Checkout failures roll back stock changes. Product deletion is blocked after a bill reference.
- **Bill history slice completed:** authenticated shop-scoped list/detail routes support pagination, bill-number and customer search, inclusive date filters, and historical snapshots. The list omits item rows to avoid loading full bill graphs. Billing has 12 integration tests; all 44 backend tests pass.
- **Dashboard slice completed:** authenticated `GET /api/shops/{shopId}/dashboard` returns daily paid sales, distinct saved customers served, sellable inventory, low-stock products, today's top sellers, and the latest three bills. All metrics are shop-scoped. Business timezone defaults to `Asia/Kolkata`; the low-stock threshold is five. Dashboard has 2 integration tests; the full backend suite has 46 passing tests.
- **Owner identifier decision:** a consistent production-ready public owner ID (such as UUID/ULID) remains a separate follow-up after Phase 7. Current sequential database IDs remain unchanged.

## 7. Empty planned modules

The `frontend/` folder is empty and remains the next planned work area.
