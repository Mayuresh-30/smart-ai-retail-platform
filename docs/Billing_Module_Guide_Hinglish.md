# Billing Module — Complete Hinglish Guide

**Status:** CASH checkout aur read-only bill history backend implemented  
**Routes:** `POST /api/shops/{shopId}/bills`, `GET /api/shops/{shopId}/bills`, `GET /api/shops/{shopId}/bills/{billId}`  
**Payment:** CASH only; UPI/payment gateway integration deferred  
**Tests:** Billing integration tests: 12 passing; full backend suite: 44 passing
**Database migration:** `backend/src/main/resources/db/manual/V4__billing_tables.sql`

Yeh guide Billing module ke purpose, files, request/response contract, request-to-database flow, stock locking, money calculation, database design, Postman walkthrough, failure cases, tests aur remaining work explain karti hai.

---

## 1. Billing module kya karta hai?

Checkout ek sale ko complete karta hai. Request mein product IDs aur quantities aati hain; prices ya totals client se nahi liye jaate. Backend:

1. Authenticated owner ke shop ki ownership verify karta hai.
2. Optional saved customer aur har product ko usi shop ke scope mein validate karta hai.
3. Har product ka stock lock karke quantity reduce karta hai.
4. Current server-side product price se line aur bill totals calculate karta hai.
5. Bill aur immutable line-item snapshots persist karta hai.
6. Completed bill response return karta hai.

Bill save aur stock reduction ek hi database transaction mein hote hain. Kisi bhi line par stock, customer, validation ya persistence error aaye toh transaction rollback hoti hai; pehle ki stock reductions bhi save nahi hoti.

---

## 2. Scope aur decisions

| Decision | Version 1 behavior |
|---|---|
| Payment method | CASH only; omitted field ka matlab bhi CASH |
| Walk-in | `customerId` absent ya `null` |
| Saved customer | Active customer, same shop ka hona chahiye |
| Product price | Database ke current product selling price se |
| Client-supplied prices/totals | Request mein allowed nahi |
| Money type | Java `BigDecimal`, database `DECIMAL(12,2)` |
| GST/adjustments | Product price GST-inclusive maana gaya hai; separate tax, discount, fee ya extra rounding nahi |
| Subtotal / grand total | V1 mein dono equal |
| Bill status | `PAID` |
| Bill number | Generated bill ID se response mein `BILL-%08d`; separate column/counter nahi |
| Bill edit/delete | Completed bills ko edit/delete karne ka endpoint nahi |
| Duplicate product lines | Reject; ek product ke quantities request mein combine karo |

Example: price `68.50`, quantity `3` ho toh line subtotal `205.50`. Agar doosri line `28.00 × 2` ho, bill total `261.50`. Request mein in values ko bhejna nahi hai; server calculate karega.

---

## 3. Package/file structure

Source root:

```text
backend/src/main/java/com/smart_ai_retail_platform/backend/billing/
```

| Package/file | Responsibility |
|---|---|
| `controller/BillingController.java` | Authenticated shop-scoped checkout, history, and detail endpoints; verifies shop ownership |
| `service/BillingService.java` | Checkout and read-only history/detail use-case interface |
| `service/impl/BillingServiceImpl.java` | Checkout transaction plus history filter validation, paging, and snapshot detail retrieval |
| `entity/Bill.java` | Bill header, shop, optional customer, payment/status, totals, timestamp, item relationship |
| `entity/BillItem.java` | Product reference plus sale-time name/price/quantity/subtotal snapshot |
| `entity/PaymentMethod.java`, `entity/BillStatus.java` | Persisted payment/status enum values; currently `CASH` and `PAID` |
| `dto/CreateBillRequest.java` | Optional customer/payment fields and non-empty validated item list |
| `dto/CreateBillItemRequest.java` | Positive product ID and positive quantity |
| `dto/BillResponse.java`, `dto/BillItemResponse.java`, `dto/BillSummaryResponse.java` | Safe detail and compact list response shapes; entities are not returned directly |
| `dto/BillHistoryFilter.java` | Typed list filters and pagination input passed from the controller to the service |
| `mapper/BillMapper.java` | MapStruct conversion to response DTOs and bill-number formatting |
| `repository/BillRepository.java` | Shop-scoped history filters/count query and shop-scoped bill-with-items detail lookup |
| `repository/BillItemRepository.java` | Checks whether a product is referenced by bill history |
| `exception/BillConflictException.java` | Billing business conflict; mapped by global handler to HTTP 409 |
| `service/impl/BillingProductHistoryChecker.java` | Billing-side implementation of Product's history-check interface |

Related Product integration:

- `product/service/ProductService.reduceStockForSale(...)` row-locks, validates and reduces stock, then returns product response values needed for the bill snapshot.
- `product/service/ProductHistoryChecker` is the Product module boundary. Product does not directly import or query the Billing repository.
- `BillingProductHistoryChecker` uses `BillItemRepository.existsByProduct_Id(...)`; a referenced product cannot be hard-deleted.
- `GlobalExceptionHandler` maps `BillConflictException` and `ProductConflictException` to `409 Conflict`.

---

## 4. API contract

### Endpoint

```http
POST /api/shops/{shopId}/bills
Authorization: Bearer <access-token>
Content-Type: application/json
```

The route is protected. The controller reads the authenticated `OwnerPrincipal` and calls `ShopService.verifyShopBelongsToOwner(...)` before checkout. A client-supplied `shopId` is not accepted in the JSON body and is not authorization proof.

### Request fields

| Field | Required? | Rule |
|---|---:|---|
| `customerId` | No | Omit or `null` for walk-in; otherwise positive ID for an active customer in this shop |
| `paymentMethod` | No | Omit or send `"CASH"`; other enum text such as `"UPI"` is rejected |
| `items` | Yes | Must contain one or more lines |
| `items[].productId` | Yes | Positive product ID belonging to this shop |
| `items[].quantity` | Yes | Positive whole number; must not exceed available stock |

Do not include `price`, `sellingPrice`, `subtotal`, or `grandTotal` in the request. They are calculated from persisted product data.

### Success response

HTTP status: `201 Created`. The standard `ApiResponse` wrapper contains `success`, `message`, `data`, and timestamp. The relevant `data` shape looks like:

```json
{
  "id": 142,
  "billNumber": "BILL-00000142",
  "shopId": 7,
  "customerId": null,
  "billDateTime": "2026-12-28T17:16:23.123",
  "paymentMethod": "CASH",
  "status": "PAID",
  "totalItems": 5,
  "subtotal": 261.50,
  "grandTotal": 261.50,
  "items": [
    {
      "id": 500,
      "productId": 21,
      "productName": "Amul Milk",
      "quantity": 3,
      "priceAtPurchase": 68.50,
      "subtotal": 205.50
    },
    {
      "id": 501,
      "productId": 22,
      "productName": "Tata Salt",
      "quantity": 2,
      "priceAtPurchase": 28.00,
      "subtotal": 56.00
    }
  ]
}
```

`billNumber` is generated by `BillMapper.formatBillNumber(id)` from the database-generated ID. It is not independently persisted. The format pads to at least eight digits; it can be longer if IDs grow beyond that width.

---

## 5. Postman walkthrough

### Prerequisites

1. Start the backend and use a configured development database.
2. Register/login an owner and create that owner's shop.
3. Create a category in that shop.
4. Create products in that shop with positive prices and enough available stock.
5. Optionally create an active saved customer in the same shop.
6. Login to obtain an access token.

Set Postman environment variables, for example:

```text
baseUrl = http://localhost:8080
shopId = <your shop ID>
accessToken = <login access token>
productMilkId = <product ID>
productSaltId = <product ID>
customerId = <optional saved customer ID>
```

For the request, use:

```text
POST {{baseUrl}}/api/shops/{{shopId}}/bills
```

Authorization: **Bearer Token** → `{{accessToken}}`.

### Walk-in checkout

Request body:

```json
{
  "items": [
    {
      "productId": 21,
      "quantity": 3
    },
    {
      "productId": 22,
      "quantity": 2
    }
  ]
}
```

`customerId` and `paymentMethod` omitted hone par walk-in CASH bill create hota hai. Agar product 21 ka current selling price `68.50` aur product 22 ka `28.00` ho, response total `261.50` hoga. Dono products ka stock respectively 3 aur 2 se kam hoga.

### Saved-customer checkout

```json
{
  "customerId": 31,
  "paymentMethod": "CASH",
  "items": [
    {
      "productId": 21,
      "quantity": 1
    }
  ]
}
```

`customerId` ko apne shop ke active customer ID se replace karo. `paymentMethod` optional hai; explicit `"CASH"` bhejna bhi valid hai.

### UPI behavior check

```json
{
  "paymentMethod": "UPI",
  "items": [
    {
      "productId": 21,
      "quantity": 1
    }
  ]
}
```

V1 mein `PaymentMethod` enum sirf `CASH` accept karta hai, isliye invalid enum JSON binding ke dauran request `400 Bad Request` hoti hai. Stock reduce nahi hona chahiye.

> IDs aur prices sample hain. Apne database mein banaye hue real IDs use karo; sale price backend current product record se lega.

---

## 6. Checkout ka code flow

```text
HTTP POST + Bearer token
  -> Security/JWT filter authenticated OwnerPrincipal banata hai
  -> BillingController request DTO validate karta hai
  -> ShopService owner/shop relation verify karta hai
  -> BillingServiceImpl.createBill(...) transaction start karta hai
  -> shop load; payment choice and duplicate product IDs validate
  -> optional customer same shop se load; inactive customer reject
  -> product IDs ascending order mein process hote hain:
       ProductService.reduceStockForSale(...)
       -> shop-scoped product row PESSIMISTIC_WRITE lock se load
       -> ACTIVE status aur sufficient stock verify
       -> stock decrement, zero par OUT_OF_STOCK status
       -> updated product data return
  -> server-side product prices se total and BillItem snapshots banate hain
  -> BillRepository.saveAndFlush(...) bill aur items save karta hai
  -> BillMapper response map karta hai (billNumber generated ID se)
  -> HTTP 201 ApiResponse return hota hai
```

### Kyon product locks ID ke order mein lagte hain?

Do checkout requests agar same products ko alag request order mein buy karein, toh lock acquisition order deadlock risk ko badha sakta hai. Service line list ko product ID ascending sort karke ek consistent lock order banati hai. Bill response mein item order bill-item IDs ke ascending order se aata hai.

### Atomicity kaise milti hai?

`BillingServiceImpl.createBill(...)` `@Transactional` hai. Product service ke stock updates Spring ke same transaction mein join hote hain. Bill items `Bill` par `CascadeType.ALL` se persist hote hain. Agar baad mein insufficient stock, invalid product/customer, amount limit, ya DB save error aaye, transaction rollback stock updates aur bill persistence ko commit hone se rokta hai.

`saveAndFlush` bill save ko transaction ke andar database tak flush karta hai; iska matlab transaction commit us method ke andar alag se nahi hota. Commit method ke transaction boundary se return par hota hai.

---

## 7. Business validation aur error cases

| Condition | Expected HTTP result | Kyon |
|---|---:|---|
| Shop authenticated owner ki nahi | 404 | Shop ownership check route ke service call se pehle fail hota hai |
| Product missing ya doosre shop ka | 404 | Product lookup current shop ID ke scope mein hota hai |
| Customer missing ya doosre shop ka | 404 | Customer lookup current shop ke scope mein hota hai |
| Customer inactive | 409 | Inactive customer se naya bill create nahi hota |
| Empty item list, missing/zero/negative ID/quantity | 400 | DTO Bean Validation |
| Invalid payment enum, jaise `UPI` | 400 | JSON enum binding V1 ke `CASH`-only enum ko reject karti hai |
| Duplicate product ID in the same bill | 409 | Service duplicate lines reject karti hai; quantities combine karo |
| Product inactive/out-of-stock ya quantity insufficient | 409 | Locked stock reduction precondition fail hoti hai |
| Bill total `DECIMAL(12,2)` ki max value se zyada | 409 | Service DB precision overflow se pehle reject karti hai |
| Missing/invalid bearer token | 401 | Security filter authentication failure |

Business errors common `ApiResponse` error envelope mein aate hain. Exact error message ko client contract ke roop mein hard-code karne ke bajaye status aur response shape par depend karna behtar hai.

---

## 8. Tables aur historical data

### `bill`

Header mein generated `id`, `shop_id`, nullable `customer_id`, `bill_date_time`, `payment_method`, `status`, `total_items`, `subtotal`, `grand_total`, `created_at`, aur `updated_at` stored hote hain.

- Bill number ke liye koi database column nahi hai.
- Foreign keys shop aur optional customer ko reference karte hain.
- Cash-only, paid-only, positive item count/totals, aur `subtotal = grand_total` constraints migration mein defined hain.
- Shop/date aur shop/customer indexes history query use cases ke liye hain.

### `bill_item`

Har purchased product ke liye line row store hoti hai:

- `bill_id`, `product_id`
- `product_name` — checkout ke waqt ka product name
- `quantity`
- `price_at_purchase`
- `subtotal`
- audit timestamps

`(bill_id, product_id)` unique hai. Isliye ek bill mein ek product ka ek hi row; duplicate request lines reject hote hain. Product ka current name/price baad mein badal sakta hai, par bill item ke name aur price snapshots purane sale ko preserve karte hain. Product relation delete protection ke liye rakha gaya hai.

### V1 amount rule

```text
line subtotal = product selling price × requested quantity
bill totalItems = sum of all line quantities
subtotal = sum of all line subtotals
grandTotal = subtotal
```

Price aur amount fields `DECIMAL(12,2)` hain. Service maximum amount `9999999999.99` se zyada total reject karti hai aur integer item-count overflow ko bhi reject karti hai.

---

## 9. Migration aur run notes

Manual schema:

```text
backend/src/main/resources/db/manual/V4__billing_tables.sql
```

Production/manual DB mein V4 apply karne se pehle:

1. Existing schema ka backup lo.
2. `owner`, `shop`, `customer`, aur `product` tables aur unke key types verify karo.
3. V1 auth, V2 category, V3 product/inventory ke baad V4 billing order maintain karo.
4. `bill` aur `bill_item` already hain ya nahi inspect karo; script ko blind repeat mat karo.
5. V4 apply karke production `ddl-auto: validate` application startup verify karo.

Dev profile Hibernate `ddl-auto: update` use karta hai aur test profile H2 `create-drop` hai. Isse production manual migration applied hone ka proof nahi milta. V4 ko is implementation ke dauran real production MySQL par apply nahi kiya gaya hai.

---

## 10. Tests kya verify karte hain?

`BillingControllerTest` ke 12 H2-backed integration tests:

1. Walk-in CASH checkout, bill number, totals, stock reduction aur item snapshots.
2. Product update ke baad bill ka purana name/price snapshot unchanged.
3. Active saved customer ke saath bill.
4. Later product par insufficient stock hone se pehle product ka stock aur bill count rollback.
5. Empty bill, duplicate product, non-positive quantity validation.
6. CASH-only payment aur monetary precision upper bound.
7. Foreign-shop product/customer rejection.
8. Inactive saved customer rejection.
9. Bill history wale product ka deletion blocked aur cross-owner checkout denied.
10. Bill history pagination, newest-first stable ordering, exact bill-number lookup, and customer search.
11. Inclusive date filters, no-result range, invalid filter, and page-size validation.
12. Product rename/reprice ke baad historical detail snapshots unchanged; doosre shop ki history/bill inaccessible.

Full test suite:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

Latest verified result: **44 tests, 0 failures, 0 errors**. Yeh H2 automated tests hain. Real MySQL migration/locking aur do genuinely concurrent checkout transactions ka production-like contention test alag se karna baaki hai.

---

## 11. Abhi implemented nahi hai / next work

- Dashboard sales aggregates.
- UPI, online payment gateway, refunds, cancellation, receipt/PDF generation.
- Bill update/delete (completed bills ko immutable rakhna expected hai).
- Production MySQL V4 application and concurrent-checkout load test.

Dashboard analytics implemented hai; next planned slice frontend workflow hai.

---

## 12. Bill History aur Detail — Implemented

Checkout ke baad owner ko purane sales dhoondhne aur complete bill dobara dekhne ki zaroorat hoti hai. Isliye history read APIs usi `billing` module mein add ki gayi hain; checkout contract aur completed bill immutability unchanged hain.

### Endpoints

#### Paginated history

```http
GET /api/shops/{shopId}/bills?page=0&size=20
Authorization: Bearer <access-token>
```

Optional query parameters:

| Parameter | Behavior |
|---|---|
| `billNumber` | Exact formatted number, jaise `BILL-00000142`; generated bill ID se match hota hai |
| `customerQuery` | Saved customer ke current name ya phone mein case-insensitive substring search; max 100 characters |
| `fromDate` | Inclusive start date, `YYYY-MM-DD` |
| `toDate` | Inclusive end date, `YYYY-MM-DD` |
| `page` | Zero-based page; default `0` |
| `size` | Page size; default `20`, allowed `1` se `100` tak |

Response standard `ApiResponse` envelope ke andar Spring `Page` shape deta hai: `content`, `number`, `size`, `totalElements`, `totalPages`, aur paging metadata. `content` mein compact bill summaries hote hain—line items nahi—taaki list request har bill ka pura item graph load na kare. Summary mein `customerName` current saved-customer record se aata hai; walk-in bill ke liye `null` hota hai.

Results newest `billDateTime` pehle aate hain. Same timestamp par generated bill ID descending order deterministic tie-breaker hai. Bill number column/counter add nahi hua; `BILL-...` ko parse karke unique bill ID par exact search hota hai.

#### Complete bill details

```http
GET /api/shops/{shopId}/bills/{billId}
Authorization: Bearer <access-token>
```

Response `BillResponse` hai aur checkout ke waqt persist hue item snapshots return karta hai: product name, product ID, quantity, purchase-time price aur line subtotal. Current product name ya price se purane bill ko kabhi recalculate nahi kiya jata. Unknown bill ID aur doosre shop ka bill `404` dete hain.

### Validation aur data decisions

- Dono GET routes pehle verify karte hain ki `{shopId}` authenticated owner ka hai; repository queries bhi shop ID se scope hoti hain.
- `fromDate` aur `toDate` inclusive calendar dates hain. Query start ko `fromDate` ke start-of-day se aur end ko `toDate + 1 day` ke start se exclusive boundary ke roop mein use karti hai.
- Bill timestamps `LocalDateTime` hain aur shared business `Clock` use karte hain. `SMART_RETAIL_BUSINESS_TIME_ZONE` ka default `Asia/Kolkata` hai; history date filters aur dashboard day boundaries dono isi configured local-time convention ko follow karte hain. Is implementation mein timezone column ya schema migration introduce nahi ki gayi. Existing stored timestamps ka meaning check karo aur deployed data ke baad timezone setting bina migration plan ke change mat karo.
- `fromDate > toDate`, malformed/out-of-range bill numbers, invalid page values, ya size `1..100` ke bahar ho toh `400 Bad Request` common API error envelope ke saath aata hai.
- Completed bills ke liye update/delete endpoint nahi hai. History read-only hai.
- Koi nayi database table ya manual SQL migration nahi chahiye; existing bill/shop/customer indexes aur bill-item snapshots use hote hain.

### Code flow

```text
GET /api/shops/{shopId}/bills
  -> BillingController verifies authenticated owner owns shop
  -> BillHistoryFilter passes query inputs to BillingService
  -> BillingService validates dates/page/size and parses bill number to ID
  -> BillRepository queries only that shop and applies filters + count query
  -> BillMapper maps each header to BillSummaryResponse
  -> ApiResponse<Page<BillSummaryResponse>>

GET /api/shops/{shopId}/bills/{billId}
  -> BillingController verifies authenticated owner owns shop
  -> BillingService requests bill by both shop ID and bill ID
  -> Repository loads bill item/product references for the detail view
  -> BillMapper returns persisted BillItem sale snapshots
```

### Verification

History integration tests verify pagination/order, exact bill-number lookup, customer search, inclusive date filters, invalid filters, snapshot-preserving detail, and cross-shop access denial.

Validation command:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

Latest result: **44 tests passed, 0 failures, 0 errors**.
