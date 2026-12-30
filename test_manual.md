# Manual API Test Runbook (Postman)

Use this guide to exercise the backend from owner registration through the dashboard. Requests follow the implemented API contracts and are ordered so each step creates the data needed by the next one.

> Run this against a local development database only. Do not paste real passwords, access tokens, or customer data into a shared Postman workspace.

## 1. Start the backend and prepare Postman

1. Start MySQL and make sure the development database from the project setup exists.
2. Configure the ignored local `.env` file with the database connection and a local JWT secret.
3. Start the backend from the repository root:

   ```powershell
   .\backend\mvnw.cmd -f .\backend\pom.xml spring-boot:run
   ```

4. Create a Postman environment with these variables:

   | Variable | Initial value |
   |---|---|
   | `baseUrl` | `http://localhost:8080` |
   | `runSuffix` | Any new five-digit value, e.g. `58321` |
   | `businessDate` | Today's date in the configured business timezone, format `YYYY-MM-DD` |
   | `accessToken` | Leave empty; captured after login |
   | `ownerId` | Leave empty; captured after registration |
   | `shopId` | Leave empty; captured after shop creation |
   | `categoryId` | Leave empty; captured after category creation |
   | `temporaryCategoryId` | Leave empty; captured for the unused category |
   | `customerId` | Leave empty; captured after customer creation |
   | `teaProductId` | Leave empty; captured after product creation |
   | `milkProductId` | Leave empty; captured after product creation |
   | `riceProductId` | Leave empty; captured after product creation |
   | `deleteProductId` | Leave empty; captured for the disposable product |
   | `billId` | Leave empty; captured after saved-customer checkout |
   | `billNumber` | Leave empty; captured after saved-customer checkout |

Choose a new `runSuffix` each time. It keeps the owner email and phone values unique in a database that retains previous test data.
The access JWT expires after a limited time (15 minutes by default). If the walkthrough takes longer, call the refresh endpoint in section 9.1 and update `accessToken` before continuing.

For protected requests, select **Authorization → Bearer Token** and use `{{accessToken}}`. Use **Body → raw → JSON** for requests with JSON below; requests marked “no body” should be sent without one. Postman should set `Content-Type: application/json` for raw JSON bodies.

Successful responses use the project envelope:

```json
{
  "success": true,
  "message": "...",
  "data": {},
  "timestamp": "..."
}
```

### Optional Postman Tests scripts for capturing IDs

Before sending a request, paste the relevant one-liner into its **Scripts → Post-response** tab. It saves the returned value into the active environment:

```javascript
pm.environment.set("ownerId", pm.response.json().data.id);
pm.environment.set("accessToken", pm.response.json().data.accessToken);
pm.environment.set("shopId", pm.response.json().data.id);
pm.environment.set("categoryId", pm.response.json().data.id);
pm.environment.set("temporaryCategoryId", pm.response.json().data.id);
pm.environment.set("customerId", pm.response.json().data.id);
pm.environment.set("teaProductId", pm.response.json().data.id);
pm.environment.set("milkProductId", pm.response.json().data.id);
pm.environment.set("riceProductId", pm.response.json().data.id);
pm.environment.set("deleteProductId", pm.response.json().data.id);
pm.environment.set("billId", pm.response.json().data.id);
pm.environment.set("billNumber", pm.response.json().data.billNumber);
```

These are alternatives, not one script to paste as-is: keep only the line matching the request. The JSON response wraps the resource in `data`. If you do not use scripts, copy the ID/token from `data` into the environment manually. In raw JSON bodies, keep ID variables **unquoted** so they are sent as numbers.

## 2. Owner registration and authentication

### 2.1 Register an owner

```http
POST {{baseUrl}}/api/owners
```

Authorization: **No Auth**.

```json
{
  "firstName": "Manual",
  "lastName": "Tester",
  "email": "manual.{{runSuffix}}@example.com",
  "phone": "98765{{runSuffix}}",
  "password": "ManualTest123!"
}
```

Expected: `201 Created`; save `data.id` as `ownerId`. Registration does not issue a login token.

### 2.2 Log in

```http
POST {{baseUrl}}/api/auth/login
```

Authorization: **No Auth**.

```json
{
  "email": "manual.{{runSuffix}}@example.com",
  "password": "ManualTest123!"
}
```

Expected: `200 OK`; save `data.accessToken` as `accessToken`. Login also sets the HttpOnly `refresh_token` cookie. Keep using the same host (`localhost`) so Postman's cookie jar can send it to refresh later.

### 2.3 Read owner profile

```http
GET {{baseUrl}}/api/owners/{{ownerId}}
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`.

### 2.4 Update owner profile

```http
PUT {{baseUrl}}/api/owners/{{ownerId}}
```

```json
{
  "firstName": "Manual",
  "lastName": "Tester Updated",
  "phone": "98765{{runSuffix}}"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `200 OK`. The update body replaces the profile values; it does not accept email or password.

## 3. Create and manage the shop

### 3.1 Create the owner's shop

```http
POST {{baseUrl}}/api/owners/{{ownerId}}/shop
```

```json
{
  "shopName": "Manual Retail {{runSuffix}}",
  "description": "Postman end-to-end API test shop",
  "address": "12 MG Road, Pune"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `shopId`.

### 3.2 Read the shop

```http
GET {{baseUrl}}/api/owners/{{ownerId}}/shop
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`.

### 3.3 Update the shop

```http
PUT {{baseUrl}}/api/owners/{{ownerId}}/shop
```

```json
{
  "shopName": "Manual Retail {{runSuffix}} Updated",
  "description": "Updated during Postman testing",
  "address": "14 MG Road, Pune"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `200 OK`.

## 4. Categories

### 4.1 Create the category used by products

```http
POST {{baseUrl}}/api/shops/{{shopId}}/categories
```

```json
{
  "name": "Manual Essentials {{runSuffix}}"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `categoryId`.

### 4.2 List categories

```http
GET {{baseUrl}}/api/shops/{{shopId}}/categories?page=0&size=20
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`; paginated results are under `data.content`.

### 4.3 Read a category

```http
GET {{baseUrl}}/api/shops/{{shopId}}/categories/{{categoryId}}
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`.

### 4.4 Update the category

```http
PUT {{baseUrl}}/api/shops/{{shopId}}/categories/{{categoryId}}
```

```json
{
  "name": "Manual Essentials {{runSuffix}} Updated"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `200 OK`.

### 4.5 Test category deletion safely

Create a second, unused category:

```http
POST {{baseUrl}}/api/shops/{{shopId}}/categories
```

```json
{
  "name": "Temporary Category {{runSuffix}}"
}
```

Save its `data.id` as `temporaryCategoryId`, then delete that unused category:

```http
DELETE {{baseUrl}}/api/shops/{{shopId}}/categories/{{temporaryCategoryId}}
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`. Do not delete `categoryId`: products will reference it, and category deletion is blocked while products use it.

## 5. Customers

### 5.1 Create a saved customer

```http
POST {{baseUrl}}/api/shops/{{shopId}}/customers
```

```json
{
  "name": "Postman Customer {{runSuffix}}",
  "phone": "98766{{runSuffix}}"
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `customerId`.

### 5.2 List customers

```http
GET {{baseUrl}}/api/shops/{{shopId}}/customers?page=0&size=20
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`.

### 5.3 Search customers by name or phone

```http
GET {{baseUrl}}/api/shops/{{shopId}}/customers?query={{runSuffix}}&page=0&size=20
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`; this should find the customer created above.

### 5.4 Read and update the customer

```http
GET {{baseUrl}}/api/shops/{{shopId}}/customers/{{customerId}}
```

```http
PUT {{baseUrl}}/api/shops/{{shopId}}/customers/{{customerId}}
```

Update request body:

```json
{
  "name": "Postman Customer {{runSuffix}} Updated",
  "phone": "98766{{runSuffix}}"
}
```

Both requests require **Bearer `{{accessToken}}`**. GET has no body; expected status for both is `200 OK`.

### 5.5 Deactivate, then reactivate the customer

These state-change requests have no JSON body:

```http
PUT {{baseUrl}}/api/shops/{{shopId}}/customers/{{customerId}}/deactivate
PUT {{baseUrl}}/api/shops/{{shopId}}/customers/{{customerId}}/activate
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `200 OK` for each. Reactivate before checkout; inactive customers cannot be used for a new bill.

## 6. Products and inventory

### 6.1 Create Tea

```http
POST {{baseUrl}}/api/shops/{{shopId}}/products
```

```json
{
  "name": "Tea {{runSuffix}}",
  "categoryId": {{categoryId}},
  "sellingPrice": 12.50,
  "quantity": 20
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `teaProductId`.

### 6.2 Create Milk

```http
POST {{baseUrl}}/api/shops/{{shopId}}/products
```

```json
{
  "name": "Milk {{runSuffix}}",
  "categoryId": {{categoryId}},
  "sellingPrice": 30.00,
  "quantity": 10
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `milkProductId`.

### 6.3 Create Rice with low stock

```http
POST {{baseUrl}}/api/shops/{{shopId}}/products
```

```json
{
  "name": "Rice {{runSuffix}}",
  "categoryId": {{categoryId}},
  "sellingPrice": 65.00,
  "quantity": 5
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `riceProductId`. Quantity `5` should qualify for the V1 dashboard low-stock rule (`quantity <= 5`).

### 6.4 List, search, filter, and read products

```http
GET {{baseUrl}}/api/shops/{{shopId}}/products?page=0&size=20
GET {{baseUrl}}/api/shops/{{shopId}}/products?query=Milk&page=0&size=20
GET {{baseUrl}}/api/shops/{{shopId}}/products?query=Milk&categoryId={{categoryId}}&page=0&size=20
GET {{baseUrl}}/api/shops/{{shopId}}/products/{{teaProductId}}
```

Authorization: **Bearer `{{accessToken}}`** for each. No body. Expected: `200 OK`.

### 6.5 Update product details and stock

```http
PUT {{baseUrl}}/api/shops/{{shopId}}/products/{{teaProductId}}
```

```json
{
  "name": "Tea {{runSuffix}} Updated",
  "categoryId": {{categoryId}},
  "sellingPrice": 12.50
}
```

Then set its stock:

```http
PATCH {{baseUrl}}/api/shops/{{shopId}}/products/{{teaProductId}}/stock
```

```json
{
  "quantity": 20
}
```

Authorization: **Bearer `{{accessToken}}`** for both. Expected: `200 OK`. The stock endpoint sets the quantity; it does not add the submitted number to existing stock.

### 6.6 Test product status

Temporarily discontinue Rice:

```http
PATCH {{baseUrl}}/api/shops/{{shopId}}/products/{{riceProductId}}/status
```

```json
{
  "status": "DISCONTINUED"
}
```

Then reactivate it before checkout:

```http
PATCH {{baseUrl}}/api/shops/{{shopId}}/products/{{riceProductId}}/status
```

```json
{
  "status": "ACTIVE"
}
```

Authorization: **Bearer `{{accessToken}}`** for both. Expected: `200 OK`. `OUT_OF_STOCK` is derived from quantity; do not set it manually through this endpoint.

### 6.7 Test product deletion safely

Create a disposable product in the same category:

```http
POST {{baseUrl}}/api/shops/{{shopId}}/products
```

```json
{
  "name": "Delete Me {{runSuffix}}",
  "categoryId": {{categoryId}},
  "sellingPrice": 1.00,
  "quantity": 1
}
```

Save its `data.id` as `deleteProductId`, then delete it before creating bills:

```http
DELETE {{baseUrl}}/api/shops/{{shopId}}/products/{{deleteProductId}}
```

Authorization: **Bearer `{{accessToken}}`**. No body. Both create and delete should succeed (`201 Created`, then `200 OK`). Products referenced by a bill cannot be deleted.

## 7. Billing and bill history

### 7.1 Create a saved-customer bill

Do this after setting `businessDate` to today's date in the configured business timezone. Use the active saved customer and the three product IDs:

```http
POST {{baseUrl}}/api/shops/{{shopId}}/bills
```

```json
{
  "customerId": {{customerId}},
  "paymentMethod": "CASH",
  "items": [
    {
      "productId": {{teaProductId}},
      "quantity": 2
    },
    {
      "productId": {{milkProductId}},
      "quantity": 3
    }
  ]
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`; save `data.id` as `billId` and `data.billNumber` as `billNumber`. The server calculates totals from current product prices: expected grand total is `115.00`. Tea stock drops by 2; Milk stock drops by 3. Do not send client-calculated prices or totals.

### 7.2 Create a walk-in bill

```http
POST {{baseUrl}}/api/shops/{{shopId}}/bills
```

```json
{
  "paymentMethod": "CASH",
  "items": [
    {
      "productId": {{riceProductId}},
      "quantity": 1
    }
  ]
}
```

Authorization: **Bearer `{{accessToken}}`**. Expected: `201 Created`. Omit `customerId` for a walk-in; Rice stock drops from 5 to 4. V1 payment is CASH-only. Keep checkout and the dashboard request close together so these bills remain within today's dashboard window.

### 7.3 List and filter bill history

Unfiltered page:

```http
GET {{baseUrl}}/api/shops/{{shopId}}/bills?page=0&size=20
```

Search by exact bill number:

```http
GET {{baseUrl}}/api/shops/{{shopId}}/bills?billNumber={{billNumber}}&page=0&size=20
```

Search by customer and today's date range:

```http
GET {{baseUrl}}/api/shops/{{shopId}}/bills?customerQuery=Postman%20Customer%20{{runSuffix}}&fromDate={{businessDate}}&toDate={{businessDate}}&page=0&size=20
```

Authorization: **Bearer `{{accessToken}}`** for each. No body. Expected: `200 OK`; results are paginated in `data.content`. `fromDate` and `toDate` use `YYYY-MM-DD` and are inclusive. `page` is zero-based; `size` is capped at 100.

### 7.4 Read a bill's snapshot details

```http
GET {{baseUrl}}/api/shops/{{shopId}}/bills/{{billId}}
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`; confirm the response includes the saved customer ID, bill totals, and item names/prices/quantities captured at checkout.

## 8. Dashboard — final business API

```http
GET {{baseUrl}}/api/shops/{{shopId}}/dashboard
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`.

Check `data` for:

- `businessDate` and `businessTimeZone` matching the configured local business date/timezone.
- `todayRevenue` including the two paid bills above: `180.00` (`115.00` + `65.00`).
- `todayBillCount` equal to `2`, assuming each checkout request was sent once.
- `savedCustomersServed` equal to `1`; the walk-in bill does not count as a saved customer.
- `totalProducts` equal to `3` (Tea, Milk, and Rice).
- `lowStockProductCount` equal to `1` (Rice at quantity `4`); `lowStockProducts` is a limited display list.
- `mostSoldProducts` including Milk (`3` units) and Tea (`2` units).
- `recentBills` containing the newest bills created above.

Dashboard V1 rules: paid bills only for revenue/count, distinct saved customers for visits, low stock means quantity `<= 5`, and the daily boundary follows `SMART_RETAIL_BUSINESS_TIME_ZONE` (default `Asia/Kolkata`). See [Dashboard_Module_Guide_Hinglish.md](docs/Dashboard_Module_Guide_Hinglish.md) for all metric definitions.

## 9. Refresh and revoke sessions (auth endpoints)

Run these after finishing all business API checks.

### 9.1 Refresh the login session

```http
POST {{baseUrl}}/api/auth/refresh
```

Authorization: **No Auth**. No body. Postman should send the `refresh_token` HttpOnly cookie from the login response and store the rotated cookie from this response. Expected: `200 OK`; replace `accessToken` with the new `data.accessToken`.

If Postman does not send the cookie, open **Cookies** for `localhost` and confirm `refresh_token` exists and its path is `/api/auth`. Keep using `localhost` consistently (do not switch between `localhost` and `127.0.0.1`).

### 9.2 Log out the current session

```http
POST {{baseUrl}}/api/auth/logout
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`; the current session is revoked and the refresh cookie is cleared. The access token should no longer work on protected routes.

### 9.3 Log in again, then log out all sessions

Log in again with the same body from section 2.2 and capture the new `accessToken`. Then call:

```http
POST {{baseUrl}}/api/auth/logout-all
```

Authorization: **Bearer `{{accessToken}}`**. No body. Expected: `200 OK`; all sessions for the owner are revoked and the refresh cookie is cleared. This is the final request because the token is no longer usable afterward.

## 10. Endpoint checklist

Use this checklist to confirm that the full implemented owner-to-dashboard path was exercised:

- [ ] `POST /api/owners`
- [ ] `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `POST /api/auth/logout-all`
- [ ] `GET /api/owners/{ownerId}`, `PUT /api/owners/{ownerId}`
- [ ] `POST`, `GET`, and `PUT /api/owners/{ownerId}/shop`
- [ ] Category create, list, detail, update, and safe delete
- [ ] Customer create, list, search, detail, update, deactivate, and activate
- [ ] Product create, list/search/filter, detail, update, stock update, status update, and safe delete
- [ ] Bill checkout (saved customer and walk-in), bill history/filter, and bill detail
- [ ] `GET /api/shops/{shopId}/dashboard`

There is no customer-delete endpoint. Stock reduction is exercised by checkout; it is not a separate public API. The internal `/api/test/not-found` route is a test utility, not part of the owner business workflow.
