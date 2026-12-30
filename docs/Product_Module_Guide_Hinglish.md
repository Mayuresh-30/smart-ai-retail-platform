# Product & Inventory Module — Complete Hinglish Guide

**Status:** Product/inventory backend vertical slice implemented  
**Backend:** Spring Boot modular monolith, Spring MVC, Spring Security, JPA/Hibernate, MySQL (development), H2 (tests)  
**Test status at implementation:** Product integration tests: 8 passing; latest full backend suite after bill history: 44 passing
**Billing integration:** Checkout now calls Product's transactional stock-reduction service. Product hard-delete is blocked if a bill item references it.

Yeh document Product module ka purpose, har package/folder ki responsibility, API-to-database code flow, inventory rules, database design, Postman walkthrough, tests, aur known limitations explain karta hai. Code samajhne ke liye is guide ko source ke saath follow kar sakte ho.

---

## 1. Product module kyun chahiye?

Shop owner ko apne shop ke sale items maintain karne hain. Har product:

- Ek shop ka hota hai.
- Usi shop ki ek category mein aata hai.
- Apna name, price aur stock quantity rakhta hai.
- Search/filter/pagination ke through list ho sakta hai.
- Sale ke dauran stock se quantity kam hoti hai; stock negative nahi hona chahiye.

Module ka route shop ke neeche hai:

```text
/api/shops/{shopId}/products
```

Is se har read/write ek shop boundary ke andar rehta hai. Client ka `shopId` akela authorization proof nahi hai: controller authenticated owner se us shop ki ownership verify karta hai.

---

## 2. Package/folder structure aur har file ka kaam

Source root:

```text
backend/src/main/java/com/smart_ai_retail_platform/backend/product/
```

### `controller/`

#### `controller/ProductController.java`

HTTP layer:

- Product endpoints aur route parameters define karta hai.
- JSON request bodies ko DTOs mein bind karta hai.
- `@Valid` se Bean Validation chalata hai.
- `ShopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId())` call karke har endpoint par owner/shop boundary enforce karta hai.
- Business logic khud nahi karta; `ProductService` ko delegate karta hai.
- Result ko standard `ApiResponse` envelope mein bhejta hai.

Typical request route flow:

```text
HTTP request
  -> ProductController
  -> authenticated OwnerPrincipal se shop ownership verify
  -> ProductService
  -> ApiResponse response
```

### `dto/`

DTO ka matlab Data Transfer Object: HTTP input/output ka contract. API JPA entity ko seedha expose nahi karti.

#### `CreateProductRequest.java`

Create request ke fields:

| Field | Type | Rule |
|---|---|---|
| `name` | String | required, non-blank, max 150 characters |
| `categoryId` | Long | required, positive |
| `sellingPrice` | BigDecimal | required, greater than 0, max 10 integer digits + 2 decimal digits |
| `quantity` | Integer | required, 0 ya usse zyada |

#### `UpdateProductRequest.java`

Product details update karta hai:

- `name`
- `categoryId`
- `sellingPrice`

Quantity aur status is request mein nahi hain. Unke liye alag endpoints hain.

#### `UpdateProductStockRequest.java`

Stock count ko set karta hai; `quantity` required aur `>= 0`. Yeh “naya stock level set karo” operation hai, sale deduction nahi.

#### `UpdateProductStatusRequest.java`

Status request mein enum value chahiye: `ACTIVE`, `OUT_OF_STOCK`, ya `DISCONTINUED`. Invalid enum text, jaise `"UNKNOWN"`, invalid JSON request maana jaata hai.

#### `ProductResponse.java`

API response mein product ID, name, category ID/name, selling price, quantity, status, `createdAt`, aur `updatedAt` aate hain. Shop entity ya doosre persistence objects response mein expose nahi hote.

### `entity/`

#### `entity/Product.java`

JPA entity, jo `product` database table ko represent karti hai. `BaseEntity` se generated ID aur audit timestamps inherit hote hain.

Important fields:

- `shop`: product kis shop ka hai.
- `category`: product ki category.
- `categoryId`: category foreign-key column ka writable scalar mapping.
- `name`: max length 150.
- `sellingPrice`: `BigDecimal`, DB precision 12 aur scale 2.
- `quantity`: integer stock.
- `status`: enum string ke roop mein DB mein save hota hai.

`categoryId` scalar field aur `category` relationship dono `category_id` ko refer karte hain. Scalar field column ko write karta hai; `category` relation response mapping aur ORM navigation ke liye read-only join hai. `shop_id` bhi category ke composite relation mein read-only join ke roop mein use hota hai. Is mapping se DB par yeh invariant express hota hai ki product ka category usi shop ka ho.

Entity par `idx_product_shop_category` aur `idx_product_shop_name` indexes define hain.

#### `entity/ProductStatus.java`

Allowed availability states:

```java
public enum ProductStatus {
    ACTIVE,
    OUT_OF_STOCK,
    DISCONTINUED
}
```

### `mapper/`

#### `mapper/ProductMapper.java`

MapStruct mapping layer:

- Create DTO -> entity; ID, relations, status, timestamps ko service/database set karta hai, isliye mapper ignore karta hai.
- Entity -> response; `category.id` aur `category.name` response ke `categoryId`/`categoryName` mein map hote hain.
- Update DTO -> existing entity; quantity, status, ID, relations, aur audit timestamps mapper overwrite nahi karta.

`unmappedTargetPolicy = ERROR` se compile time par unmapped fields ka issue pakda jaata hai.

### `repository/`

#### `repository/ProductRepository.java`

Spring Data JPA persistence/query layer:

- `findByIdAndShopId`: ek product ko ID + shop dono se scope karta hai.
- `findByIdAndShopIdForUpdate`: wahi scoped lookup, lekin `PESSIMISTIC_WRITE` database lock ke saath.
- `searchProducts`: optional name query, optional category filter, aur `Pageable` ke saath paginated results.
- `existsByShopIdAndCategoryId`: category use check; Category module category delete karne se pehle isse poochta hai.

Repository data access karta hai; validation/workflow service mein rehta hai.

### `service/`

#### `service/ProductService.java`

Product use cases ka interface. Controller aur doosre backend modules is abstraction se kaam karte hain; implementation details se direct coupling nahi hoti.

Methods:

- Create/get/list products
- Update details
- Update inventory quantity
- Update availability status
- Delete product
- `reduceStock(...)` — service-level stock reduction use case
- `reduceStockForSale(...)` — Billing checkout ke liye locked stock reduction; remaining product response historical bill-line snapshot banane ke kaam aata hai

### `service/impl/`

#### `service/impl/ProductServiceImpl.java`

Core product rules yahan apply hote hain:

- Shop/category resolve aur validate karna.
- Product name trim karna aur repeated whitespace ko single space banana.
- Initial/current status decide karna.
- Search results ko response DTO mein map karna.
- Stock writes ke liye locked product load karna.
- Insufficient stock par conflict throw karna.

Class read-only transaction default rakhti hai; mutations `@Transactional` hain.

#### `service/impl/ProductCategoryUsageChecker.java`

Yeh Product module ka Spring component hai jo Category module ke `CategoryUsageChecker` interface ko implement karta hai. Iska ek kaam hai `ProductRepository.existsByShopIdAndCategoryId(...)` se check karna ki category abhi product mein use ho rahi hai ya nahi.

Category module product repository ko direct import/use nahi karta: interface Category side par hai, implementation Product side par. Isse modular boundary bani rehti hai.

### `exception/`

#### `exception/ProductNotFoundException.java`

Requested product ID us shop mein na mile toh throw hota hai; global handler isse HTTP **404** banata hai.

#### `exception/ProductConflictException.java`

Business rule conflict, jaise stock insufficient ya zero stock par product activate karna; global handler isse HTTP **409** banata hai.

### Product tests

```text
backend/src/test/java/com/smart_ai_retail_platform/backend/product/controller/
└── ProductControllerTest.java
```

Yeh H2 + Spring Boot + MockMvc integration tests chalata hai. Test har case ke liye owner/shop/login/category arrange karta hai, actual HTTP routes invoke karta hai, aur test transaction ke baad data rollback karta hai.

### Database migration

```text
backend/src/main/resources/db/manual/
└── V3__product_inventory_tables.sql
```

Manual schema migration—yeh apne aap Flyway se run nahi hoti; project mein migration tool configured nahi hai.

---

## 3. Product database design

V3 SQL roughly yeh `product` table banata hai:

| Column | Meaning |
|---|---|
| `id` | auto-generated product ID, primary key |
| `shop_id` | owning shop |
| `category_id` | required category |
| `name` | product name, max 150 |
| `selling_price` | `DECIMAL(12,2)` |
| `quantity` | integer stock |
| `status` | enum name string |
| `created_at`, `updated_at` | audit timestamps |

Constraints/indexes:

- `fk_product_shop`: product ka shop existing hona chahiye.
- `fk_product_category_same_shop`: `(category_id, shop_id)` ko category ke `(id, shop_id)` se match hona zaroori. Isse direct SQL/API bug ke through doosre shop ki category attach karna DB level par bhi roka jaata hai.
- `ck_product_selling_price_positive`: price zero se bada.
- `ck_product_quantity_nonnegative`: quantity negative nahi.
- `ck_product_status_quantity`: `ACTIVE` ke saath quantity positive, `OUT_OF_STOCK` ke saath zero, aur `DISCONTINUED` kisi bhi stock count ke saath allowed.
- Shop/category aur shop/name indexes.
- Category table par `(id, shop_id)` unique constraint, jo composite foreign key target ke liye required hai.

### Migration ko lekar zaroori baat

V3 script `ALTER TABLE category ADD CONSTRAINT uk_category_id_shop ...` chalata hai. Agar Hibernate `ddl-auto: update` pehle hi yeh unique constraint bana chuka ho, toh V3 dobara chalane par duplicate constraint error aa sakta hai. Production/manual database mein pehle `SHOW CREATE TABLE category;` aur `SHOW CREATE TABLE product;` se actual schema inspect karo; backup lo; phir jo migration statements missing hon wahi apply karo. Script ko blind repeat karne ke liye idempotent nahi banaya gaya hai.

Dev profile mein Hibernate `ddl-auto: update` schema ko update karne ki koshish karta hai. Prod profile `ddl-auto: validate` use karta hai—yeh schema banata/modify nahi karta, sirf mismatch detect karta hai. MySQL check constraints enforce karne ke liye MySQL 8.0.16+ ka use karo.

---

## 4. Business behavior aur status lifecycle

### Create product

- Name trim hota hai; repeated spaces collapse hote hain. `"  Whole   Milk "` DB mein `"Whole Milk"` hota hai.
- Category ko `CategoryService.getCategory(shopId, categoryId)` se usi shop ke scope mein verify kiya jaata hai.
- Price/quantity validation controller ke `@Valid` request DTO se hoti hai.
- Quantity `0` ho toh initial status `OUT_OF_STOCK`; positive ho toh `ACTIVE`.
- Product name ki uniqueness enforce nahi ki gayi—same shop mein duplicate product names allowed hain.

### Stock level ko manually set karna

`PATCH /stock` quantity ko absolute value se replace karta hai:

- Quantity `> 0`: agar product `DISCONTINUED` nahi hai toh status `ACTIVE`.
- Quantity `0`: agar product `DISCONTINUED` nahi hai toh status `OUT_OF_STOCK`.
- `DISCONTINUED` product ka status stock badalne/ghatane se nahi badalta.

Isliye discontinued item replenish ho jaaye tab bhi woh automatic sale ke liye active nahi hota. Use explicitly `ACTIVE` status dena hoga, aur quantity positive honi chahiye.

### Status manually badalna

- `DISCONTINUED` set kiya ja sakta hai.
- `ACTIVE` tabhi set ho sakta hai jab quantity positive ho.
- `OUT_OF_STOCK` manually set nahi kar sakte: woh quantity zero se derive hota hai.
- Status aur stock writes row lock ke andar kiye jaate hain.

### Sale ke waqt stock ghatana

`reduceStock(shopId, productId, quantity)` and `reduceStockForSale(shopId, productId, quantity)` service use cases:

1. Deduction amount positive hona chahiye.
2. Product row `PESSIMISTIC_WRITE` lock ke saath load hota hai.
3. Product `ACTIVE` hona aur current quantity requested quantity se kam na hona zaroori hai.
4. Quantity subtract hoti hai.
5. Remaining quantity zero ho toh status `OUT_OF_STOCK`, warna `ACTIVE`.
6. Transaction save karti hai.

Stock reduction **public HTTP endpoint nahi hai**. Billing service is operation ko bill save karne ke saath same transaction mein call karti hai. Isliye Postman se sale reduction test karne ka separate route nahi hai; checkout route `POST /api/shops/{shopId}/bills` hai.

### Product delete aur history

Product `DELETE` endpoint tab conflict return karta hai jab bill item us product ko reference karta ho. Iske alawa Product use hone par category delete bhi blocked hai.

---

## 5. End-to-end code flow

### Create request ka flow

```text
POST /api/shops/{shopId}/products
  -> Spring Security JWT filter token verify karta hai
  -> Controller request JSON ko CreateProductRequest banata hai
  -> @Valid name/categoryId/price/quantity check karta hai
  -> Controller shopId ko authenticated OwnerPrincipal ke against verify karta hai
  -> ProductServiceImpl shop load karta hai
  -> CategoryService se category ko isi shop mein verify karta hai
  -> ProductMapper request fields ko Product entity mein map karta hai
  -> Service relations + normalized name + initial status set karta hai
  -> ProductRepository.save(entity)
  -> ProductMapper entity ko ProductResponse mein convert karta hai
  -> Controller HTTP 201 + ApiResponse bhejta hai
```

Representative service logic ka simplified view:

```java
Shop shop = getShop(shopId);
Category category = getCategoryReference(shopId, request.getCategoryId());

Product product = productMapper.toEntity(request);
product.setName(normalizeName(request.getName()));
product.setShop(shop);
product.setCategory(category);
product.setCategoryId(request.getCategoryId());
product.setStatus(request.getQuantity() == 0
        ? ProductStatus.OUT_OF_STOCK
        : ProductStatus.ACTIVE);

return productMapper.toResponse(productRepository.save(product));
```

Yeh example actual code ka flow dikhata hai; real implementation mein status helper method `statusForQuantity(...)` use hota hai.

### List/search/filter ka flow

```text
GET /api/shops/{shopId}/products?query=milk&categoryId=4&page=0&size=10
  -> JWT + owner/shop verification
  -> optional categoryId ko same shop ke against verify
  -> query trim; blank query ko no-query treat
  -> ProductRepository paginated search
  -> each entity -> ProductResponse
  -> ApiResponse<Page<ProductResponse>>
```

Query name ko case-insensitive substring match karti hai. Category filter aur name search ek saath use ho sakte hain. `page` zero-based hai; `size` requested page size hai. Sort query Spring `Pageable` syntax se di ja sakti hai, e.g. `sort=name,asc`.

### Stock reduction ka concurrency example

Maan lo stock `2` hai aur do checkout requests ek saath 2-2 pieces bechne ki koshish karti hain:

```text
Request A product row lock leti hai -> 2 available -> 2 subtract -> stock 0
Request B lock ke liye wait karti hai -> phir updated stock 0 padhti hai -> conflict
```

Isse dono requests purana `2` padh kar stock `-2` nahi bana sakti. Actual database isolation/locking ka behavior production mein MySQL par bhi verify karo; test suite H2 par chalti hai.

---

## 6. API reference

Har `/api/shops/...` route ke liye:

```http
Authorization: Bearer <accessToken>
Content-Type: application/json
```

Access token `POST /api/auth/login` ke response ke `data.accessToken` se aata hai. Login refresh cookie bhi set karta hai; manual bearer-token API calls ke liye Postman Authorization tab mein access token paste karo. Access JWT default 15 minutes ka hota hai.

Base route:

```text
http://localhost:8080/api/shops/{shopId}/products
```

| Method | Path | Purpose | Expected success |
|---|---|---|---|
| POST | `/api/shops/{shopId}/products` | Product create | 201 |
| GET | `/api/shops/{shopId}/products/{productId}` | One product read | 200 |
| GET | `/api/shops/{shopId}/products` | List/search/filter/page | 200 |
| PUT | `/api/shops/{shopId}/products/{productId}` | Name/category/price update | 200 |
| PATCH | `/api/shops/{shopId}/products/{productId}/stock` | Set stock quantity | 200 |
| PATCH | `/api/shops/{shopId}/products/{productId}/status` | Set ACTIVE/DISCONTINUED | 200 |
| DELETE | `/api/shops/{shopId}/products/{productId}` | Delete product | 200 |

#### Create

```json
{
  "name": "Tata Salt 1kg",
  "categoryId": 1,
  "sellingPrice": 28.00,
  "quantity": 40
}
```

#### List all / paginated

```http
GET /api/shops/1/products?page=0&size=10
```

#### Search and category filter

```http
GET /api/shops/1/products?query=milk&categoryId=1&page=0&size=10
```

#### Update product details

Quantity/status change nahi hote:

```json
{
  "name": "Tata Iodized Salt 1kg",
  "categoryId": 1,
  "sellingPrice": 30.00
}
```

#### Set stock

Yeh current quantity ko `8` set karega; “minus 8” nahi karega:

```json
{
  "quantity": 8
}
```

#### Discontinue / reactivate

```json
{
  "status": "DISCONTINUED"
}
```

Reactivate karne ke liye quantity pehle positive ho aur phir:

```json
{
  "status": "ACTIVE"
}
```

`OUT_OF_STOCK` request karne ke bajaye `/stock` endpoint se quantity `0` set karo.

### Error responses

Responses standard envelope use karte hain:

```json
{
  "success": false,
  "message": "meaningful error message",
  "data": null,
  "timestamp": "..."
}
```

Relevant status codes:

- **400 Bad Request:** blank name, missing field, non-positive price/category ID, negative quantity, invalid JSON/enum.
- **401 Unauthorized:** bearer token missing/invalid/expired/revoked.
- **404 Not Found:** shop current owner ka nahi, product shop mein nahi, ya category us shop mein nahi.
- **409 Conflict:** insufficient stock, zero-stock product ko ACTIVE karna, manually `OUT_OF_STOCK` set karna, ya category abhi product use kar rahi ho.

---

## 7. Full Postman walkthrough: account se 3 products tak

### Pehle environment/variables

Postman environment mein optional variables banao:

```text
baseUrl = http://localhost:8080
ownerId = (account response se)
shopId = (shop response se)
categoryId = (category response se)
accessToken = (login response se)
```

Har step ke response mein `data` ke andar returned ID dekho. IDs assume karke `1` mat maan lena—database pehle use hua ho toh IDs alag honge.

### Step 1 — Account register

```http
POST {{baseUrl}}/api/owners
Content-Type: application/json
```

```json
{
  "firstName": "Aarav",
  "lastName": "Sharma",
  "email": "aarav.sharma.demo@example.com",
  "phone": "9876501234",
  "password": "RetailDemo123!"
}
```

Response `data.id` -> `ownerId`. Registration public hai, is request par Bearer token nahi chahiye.

### Step 2 — Login

```http
POST {{baseUrl}}/api/auth/login
Content-Type: application/json
```

```json
{
  "email": "aarav.sharma.demo@example.com",
  "password": "RetailDemo123!"
}
```

`data.accessToken` -> Postman environment ka `accessToken`. Protected request ke Authorization tab mein **Bearer Token** choose karke token paste/set karo.

### Step 3 — Shop create

```http
POST {{baseUrl}}/api/owners/{{ownerId}}/shop
Authorization: Bearer {{accessToken}}
Content-Type: application/json
```

```json
{
  "shopName": "Aarav Daily Needs",
  "description": "Postman product testing shop",
  "address": "12 MG Road, Pune"
}
```

Response `data.id` -> `shopId`.

### Step 4 — Category create

```http
POST {{baseUrl}}/api/shops/{{shopId}}/categories
Authorization: Bearer {{accessToken}}
Content-Type: application/json
```

```json
{
  "name": "Daily Essentials"
}
```

Response `data.id` -> `categoryId`.

### Step 5 — Teen product create requests

Har item ke liye `POST {{baseUrl}}/api/shops/{{shopId}}/products` chalao; Bearer token required. Har JSON body mein Step 4 ka actual `categoryId` use karo.

**Product 1**

```json
{
  "name": "Tata Salt 1kg",
  "categoryId": {{categoryId}},
  "sellingPrice": 28.00,
  "quantity": 40
}
```

**Product 2**

```json
{
  "name": "Amul Gold Milk 1L",
  "categoryId": {{categoryId}},
  "sellingPrice": 68.50,
  "quantity": 25
}
```

**Product 3**

```json
{
  "name": "Aashirvaad Atta 5kg",
  "categoryId": {{categoryId}},
  "sellingPrice": 285.00,
  "quantity": 15
}
```

Note: Postman raw JSON editor mein `{{categoryId}}` variable substitution support karta hai. Agar substitution nahi ho, pehle category response ka numeric ID copy karke JSON mein number ki tarah paste karo—quotes ke andar string mat banao.

### Step 6 — Verify list/filter

```http
GET {{baseUrl}}/api/shops/{{shopId}}/products?page=0&size=10
Authorization: Bearer {{accessToken}}
```

Search:

```http
GET {{baseUrl}}/api/shops/{{shopId}}/products?query=milk&page=0&size=10
Authorization: Bearer {{accessToken}}
```

Search + category:

```http
GET {{baseUrl}}/api/shops/{{shopId}}/products?query=milk&categoryId={{categoryId}}&page=0&size=10
Authorization: Bearer {{accessToken}}
```

Product response mein `id`, normalized `name`, `categoryId`, `categoryName`, `sellingPrice`, `quantity`, `status`, timestamps verify karo.

### Step 7 — Inventory transitions test

Ek product ka `productId` response se lo. Stock zero:

```http
PATCH {{baseUrl}}/api/shops/{{shopId}}/products/{{productId}}/stock
Authorization: Bearer {{accessToken}}
Content-Type: application/json
```

```json
{
  "quantity": 0
}
```

Response mein `quantity: 0`, `status: "OUT_OF_STOCK"` expected. Ab `PATCH .../status` body `{"status":"ACTIVE"}` bhejo—409 expected. Stock ko `{"quantity":5}` set karne par status wapas `ACTIVE` hota hai.

### Duplicate data aur cleanup

- Account email/phone aur shop owner uniqueness constraints ki wajah se sample requests ko dobara chalane par conflict ho sakta hai. Naye email/phone use karo ya pehle created test data ko apne dev DB workflow se clean karo.
- Ek hi shop mein category name normalized form mein unique hai; same name ko dobara create karna conflict hai.
- Product names unique nahi hain; same name ke multiple products allowed hain.
- Product wali category delete karne par 409 milega. Product delete karne ke baad category delete allowed ho sakti hai.
- Product DELETE bill-item references check karta hai; referenced product hard-delete nahi ho sakta.

---

## 8. Tests kya verify karte hain?

`ProductControllerTest` ke 8 integration tests:

1. Product create -> get -> update -> delete lifecycle.
2. Name search + category filter + pagination.
3. Doosre shop ki category apne shop ke product mein lagane par reject.
4. Doosre owner se product read/delete karne par 404.
5. Blank name, zero price, negative stock par 400.
6. Stock zero/positive transitions; discontinued status preserve; invalid status/action conflict.
7. Product wali category delete par conflict; product delete karne ke baad category deletion.
8. Stock reduction mein overselling reject aur quantity/status verify.

Backend suite run:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

Product implementation ke waqt 32 tests the. Billing checkout aur history add hone ke baad latest verified full-suite result: **44 tests, 0 failures, 0 errors**. Yeh automated H2 tests hain; production MySQL migration/locking ko independently verify karna deployment responsibility hai.

---

## 9. Kya abhi included nahi hai / next engineering tasks

- Billing checkout endpoint/entity implemented hai; CASH-only checkout saved customer ya walk-in support karta hai.
- `reduceStockForSale` service operation ko Billing same transaction ke andar call karti hai; yeh public HTTP operation nahi hai.
- Bill history list/detail, filtering/pagination implemented hain; dashboard, UPI payment, aur frontend abhi baaki hain.
- Manual stock set endpoint absolute quantity replace karta hai; quantity add/subtract movement ledger ya inventory audit history nahi hai.
- Product-level unique SKU/barcode field nahi hai.
- Category filter, name search, pagination implemented; Dashboard V1 counts `ACTIVE`/`OUT_OF_STOCK` products and uses a five-unit low-stock threshold. Per-product thresholds, supplier, purchase orders, and stock movement audit future scope hain.
- Concurrency behavior integration tests mein do truly parallel DB transactions se simulate nahi hua; lock-based implementation code mein hai, production DB par contention test billing phase mein add karna chahiye.
- `V3__product_inventory_tables.sql` ko existing category schema dekh kar apply karna hai. Existing constraint/table ho toh blind migration repeat na karo.
- Frontend/product UI abhi implemented nahi; APIs Postman se test ho sakte hain.

Dashboard analytics implemented hai. Next planned vertical slice frontend workflow hai; UPI payment filhaal deferred hai.
