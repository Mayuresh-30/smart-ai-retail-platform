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

---

# Additional Product Roadmap: Unit-Aware Inventory and Billing

- **Added:** 30 December 2026
- **Scope:** Extend product inventory and checkout so the same shop can sell count-based products, weighed products, and liquid products without ambiguous quantities or client-controlled prices.
- **Relationship to this document:** This is a separate product feature plan appended here at the user's request. It is not part of the authentication-security remediation plan above.
- **Status:** Planning only; no implementation is included in this section.

## 1. Problem and current system

The current product request stores an integer `quantity` and a `sellingPrice` without a unit. Checkout line items also store integer `quantity`; billing obtains the current product price on the server and snapshots it on the bill. This works for products sold as whole pieces, but does not say whether `250` means 250 pieces, 250 grams, or 250 millilitres. It also cannot correctly calculate a partial-weight or partial-volume sale.

The unit model must be explicit before the frontend is built. Otherwise the UI, inventory, checkout, bill history, and dashboard could interpret the same quantity differently.

## 2. V1 design decisions

### 2.1 Supported stock units and price bases

Store inventory in integer base units. Use only the following combinations for the first release:

| Product kind | `quantityUnit` (stock/sale quantity) | `priceUnit` (catalog price basis) | Example |
|---|---|---|---|
| Count | `PIECE` | `PIECE` | 3 soap bars at ₹25 per piece |
| Weight | `GRAM` | `KILOGRAM` | 250 g rice at ₹80 per kg |
| Liquid volume | `MILLILITRE` | `LITRE` | 500 ml oil at ₹150 per litre |

Do not store fractional kilograms/litres or floating-point stock. A product with 2.5 kg on hand is stored as `2500 GRAM`; a product with 1.5 L on hand is stored as `1500 MILLILITRE`. V1 accepts whole pieces, whole grams, and whole millilitres. Arbitrary unit conversion, packaged-unit conversion (for example, one box equals 12 pieces), and other dimensions are out of scope.

### 2.2 Product and checkout contract

Keep the existing integer `quantity` field as the stored count, and add the unit fields that define its meaning. Product creation should use an explicit contract like:

```json
{
  "name": "Basmati Rice",
  "categoryId": 12,
  "quantity": 10000,
  "quantityUnit": "GRAM",
  "sellingPrice": 80.00,
  "priceUnit": "KILOGRAM",
  "lowStockThreshold": 1000
}
```

`sellingPrice` is the catalog rate for exactly one `priceUnit`; it remains editable only through the authenticated product-management workflow, not on a bill line. Checkout must continue to accept product IDs and quantities—not client-supplied prices or totals. A weight/volume line should be explicit:

```json
{
  "items": [
    {
      "productId": 45,
      "quantity": 250,
      "quantityUnit": "GRAM"
    }
  ]
}
```

The backend loads the product's authoritative quantity unit, price, and price basis; it rejects a unit that does not match the product. New frontend requests always send the unit. To preserve current piece-based clients during transition, omission may remain accepted only for products whose unit is `PIECE`; omission for a gram- or millilitre-based product must fail validation rather than guess.

Changing a product's measurement unit after creation is not a normal product update: it would reinterpret existing stock and make historical quantities ambiguous. Keep the unit immutable after creation. If a shop needs to change a product from count to weight/volume, create a replacement product and reconcile stock deliberately.

### 2.3 Price calculation and history

Billing remains server-authoritative:

- `PIECE`: `quantity × sellingPrice`
- `GRAM`: `quantityInGrams × pricePerKilogram ÷ 1000`
- `MILLILITRE`: `quantityInMillilitres × pricePerLitre ÷ 1000`

Use `BigDecimal`, never binary floating-point, and round each line subtotal to two currency decimal places with `HALF_UP`; sum those rounded line subtotals for the bill total. Product prices continue to include GST; this plan adds no tax, discount, or cashier price override.

Each bill item must snapshot the unit and price basis used at sale, in addition to the existing product name, integer quantity, purchase price, and subtotal. Bill history/detail and any receipt output must display the historical unit (for example, `250 GRAM` at `₹80/KILOGRAM`) even if the current product name or price later changes.

### 2.4 Inventory and dashboard compatibility

- Existing stock-locking and transactional checkout remain in place. The locked integer quantity is decreased by pieces, grams, or millilitres according to the product's immutable unit; stock must never become negative.
- Replace the global dashboard low-stock threshold of five with a positive per-product `lowStockThreshold` stored in that product's quantity unit. Existing piece products are backfilled with threshold `5`; new weight/volume products provide an appropriate threshold such as `500 GRAM` or `500 MILLILITRE`. Low stock remains `quantity <= lowStockThreshold`, excluding discontinued products. Dashboard responses include quantity units and thresholds.
- Raw quantity totals across pieces, grams, and millilitres are not comparable. Change the dashboard's cross-product “most sold” ranking to **sales revenue**, and include quantity with its unit in each result. Update the dashboard label, requirements, API documentation, and tests so “top selling” has one meaningful cross-unit definition.
- Total-product counts, shop ownership checks, categories, customers, and cash-only payment rules stay unchanged.

## 3. Required implementation phases

Complete this backend work before frontend implementation. Keep each phase small and preserve the existing module boundary: Billing must use Product service contracts, not Product repositories.

### Phase U1 — Lock the unit-aware API and business contract

1. Update product create/read/stock and checkout DTO contracts with explicit quantity and price units; document that product update changes a price only in the product's immutable price unit.
2. Confirm whole-gram/whole-millilitre precision, line-rounding behavior, and the per-product low-stock threshold.
3. Update dashboard requirements from raw “units sold” ranking to revenue ranking, preserving quantity/unit as supporting information.
4. Define compatibility: missing units default to `PIECE` for legacy product creation and are allowed at checkout only for `PIECE` products. Do not silently infer a weight/volume unit.

**Exit criteria:** A product API response tells the caller how to interpret every stock quantity and catalog price; each checkout line's requested unit is unambiguous; the dashboard's ranking and low-stock rules are unit-safe.

### Phase U2 — Migrate product and bill-item storage safely

1. Add product fields for quantity unit, price unit, and low-stock threshold. Keep stock quantity as an integer; do not convert its SQL type to floating point.
2. Add bill-item snapshot fields for quantity unit and price unit at sale.
3. Create the next sequential manual schema migration after inspecting existing migration scripts. Backfill all existing products and bill items as `PIECE`, set existing product thresholds to `5`, and leave existing quantities, prices, totals, and bill snapshots unchanged.
4. Update JPA entities, enum persistence, request/response DTOs, and mappers. Ensure defaults exist in both the migration and application behavior so a partially configured environment cannot create an ambiguous product.
5. Verify the migration against a copy of an existing database and a clean database before deployment; document backup and rollback requirements.

**Exit criteria:** Existing records retain their current meaning and values; a fresh database and an upgraded database produce the same unit-aware API contract.

### Phase U3 — Make product and inventory operations unit-aware

1. Add unit and price-basis validation in the Product service: permit only `PIECE/PIECE`, `GRAM/KILOGRAM`, and `MILLILITRE/LITRE`.
2. Require explicit units for new weight/volume products; default old omitted product units to `PIECE` only. Keep measurement units immutable after creation.
3. Keep stock update and checkout reductions as non-negative integers in the product's configured unit. Include units and low-stock thresholds in product responses.
4. Replace the dashboard's fixed threshold query with shop-scoped per-product threshold queries. Keep deterministic low-stock ordering (lowest quantity-to-threshold ratio, then product ID) because quantities in different units cannot be directly compared.

**Exit criteria:** Piece, gram, and millilitre products can be created, searched, updated, and stocked without interpreting a quantity from its numeric value alone; per-product low-stock behavior is correct.

### Phase U4 — Calculate unit-aware checkout and preserve bill history

1. Extend Billing's Product service boundary to return the authoritative unit and price basis; do not add direct Product repository access from Billing.
2. Validate each requested line unit against its product and reject mismatches before committing stock or bill writes.
3. Implement the three server-side price formulas with `BigDecimal` and the agreed per-line `HALF_UP` rounding. Enforce quantity, currency precision, and maximum bill amount limits compatible with the database columns. Do not accept a price, subtotal, or grand total from the client.
4. Continue locking stock rows and saving bill plus item snapshots in one transaction. Reduce stock in integer base units and preserve rollback behavior for every failure.
5. Persist and return historical quantity unit and price unit so bill list/detail and future receipts remain interpretable after catalog changes.

**Exit criteria:** A 250 g sale at ₹80/kg totals ₹20.00; a 500 ml sale at ₹150/L totals ₹75.00; an insufficient gram/ml stock sale is rejected without changing stock or creating a bill; bill history retains sale-time units and price basis.

### Phase U5 — Adapt analytics, documentation, and frontend contract

1. Update dashboard inventory projections to return unit-aware stock/threshold data and use per-product low-stock rules.
2. Rank top-selling products by revenue across mixed measurement types; include sold quantity and unit in the response. Keep existing daily revenue, paid-bill, saved-customer, timezone, total-product, and recent-bill behavior otherwise unchanged.
3. Update requirements, database design, backend journey, product/billing/dashboard guides, and `test_manual.md` with piece, gram, and millilitre examples and the rounding rule.
4. Update the planned frontend contract: display `₹/PIECE`, `₹/KG`, or `₹/L`; offer unit-appropriate quantity entry; send quantity and unit; show a price preview while treating the server response as authoritative.
5. Do not expose an editable checkout price. If discounts or manager overrides are later required, design them as a separate authorized and auditable billing capability.

**Exit criteria:** API, dashboard, bill history, manual Postman samples, and planned UI use the same unit and pricing semantics.

## 4. Verification plan

Add focused integration tests before considering this feature complete:

- Existing product requests without units still create/read piece-based products; existing bill totals and dashboard behavior remain unchanged for those products.
- Create weight and liquid products with integer base-unit stock and price bases; reject invalid unit/price combinations and non-positive thresholds.
- Checkout with 100 g, 250 g, and 500 ml; verify formula, `HALF_UP` line rounding, total calculation, and exact stock reduction.
- Reject missing/mismatched units for weight/liquid checkout, fractional/zero/negative quantities, and overselling; verify transaction rollback leaves inventory and bill history unchanged.
- Verify price edits affect only new bills, while prior bill detail retains its sale-time product name, quantity unit, price basis, and subtotal.
- Verify low-stock thresholds for pieces, grams, and millilitres and verify mixed-unit dashboard ranking by revenue.
- Verify owner/shop isolation and full backend suite compatibility after the schema migration.

## 5. Delivery order and release gate

**Dependency order:** API/business contract → database migration and backfill → Product/Inventory unit support → Billing calculation and immutable snapshots → Dashboard/history updates → Postman/docs updates → frontend integration.

Do not begin the weight/liquid frontend flow until Phases U1–U5 and the migration/rollback verification pass. Before using the change in a deployed environment, confirm whether any clients depend on the old implicit-piece checkout contract; if so, retain the stated piece-only compatibility behavior or publish a versioned API rather than silently changing quantity meaning.
