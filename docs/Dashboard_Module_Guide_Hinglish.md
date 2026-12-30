# Dashboard Module Guide (Hinglish)

## 1. Dashboard ka purpose

Dashboard shop owner ko ek jagah par aaj ki paid sales, inventory health, aaj ke top-selling products, aur recent bills dikhata hai. Ye **read-only analytics module** hai: yahan se bill, product, ya stock update nahi hota.

Endpoint:

```http
GET /api/shops/{shopId}/dashboard
Authorization: Bearer <access-token>
```

Successful response standard `ApiResponse` envelope ke andar hota hai:

```json
{
  "success": true,
  "message": "Dashboard Fetched Successfully",
  "data": {
    "businessDate": "2026-11-11",
    "businessTimeZone": "Asia/Kolkata",
    "todayRevenue": 1250.00,
    "todayBillCount": 8,
    "savedCustomersServed": 5,
    "totalProducts": 42,
    "lowStockProductCount": 4,
    "lowStockProducts": [
      {
        "productId": 11,
        "productName": "Tea",
        "quantity": 0,
        "status": "OUT_OF_STOCK"
      }
    ],
    "mostSoldProducts": [
      {
        "productId": 8,
        "productName": "Milk",
        "unitsSold": 12
      }
    ],
    "recentBills": []
  }
}
```

Example sirf response shape samjhane ke liye hai; values shop ke persisted data se calculate hoti hain.

## 2. Access control aur shop scope

- Route authenticated owner ke liye hai.
- Controller pehle verify karta hai ki requested `shopId` current owner ka hai. Doosre owner ka shop ID use karke dashboard data nahi milna chahiye.
- Har billing aur inventory read ko bhi wahi `shopId` diya jata hai; analytics all-shop/global data query nahi karta.
- Successful request `200` return karti hai. Authentication aur authorization errors project ke standard security/error response se handle hote hain.

## 3. Metric definitions — V1

Definitions ko vague chhodne se dashboard cards alag-alag meanings dikha sakte the; isliye V1 rules fixed hain:

| Response field | Calculation |
|---|---|
| `businessDate` | Configured business timezone mein current local date. |
| `businessTimeZone` | `SMART_RETAIL_BUSINESS_TIME_ZONE`; default `Asia/Kolkata`. |
| `todayRevenue` | Aaj ke `PAID` bills ka grand-total sum; koi paid bill na ho to `0.00`. |
| `todayBillCount` | Aaj ke `PAID` bills ki count. |
| `savedCustomersServed` | Aaj paid bill karne wale distinct saved customer IDs ki count. Walk-in bills exclude hain, kyunki unke paas saved-customer identity nahi hoti. |
| `totalProducts` | `ACTIVE` aur `OUT_OF_STOCK` product count. `DISCONTINUED` exclude hai. |
| `lowStockProductCount` | `ACTIVE`/`OUT_OF_STOCK` products jinki quantity `<= 5` hai. Out-of-stock include, discontinued exclude. |
| `lowStockProducts` | Usi low-stock set ke paanch tak products; quantity ascending, phir product ID ascending. Count poore matching set ka hai, sirf displayed paanch ka nahi. |
| `mostSoldProducts` | Aaj ke paid bill items se top paanch products, units sold descending; tie mein product ID ascending. Naam current product record se aata hai, bill snapshot se nahi. |
| `recentBills` | Puri history ke latest teen bills; sirf aaj ke bills nahi. Existing compact bill summary fields use hote hain. |

Business date ke liye half-open interval use hota hai: configured timezone mein aaj `00:00` inclusive se kal `00:00` exclusive. Isse midnight boundary par next-day bill galti se aaj ke metric mein include nahi hota.

## 4. Timezone aur bill timestamps

`application.yml` property:

```yaml
app:
  business-time-zone: ${SMART_RETAIL_BUSINESS_TIME_ZONE:Asia/Kolkata}
```

`BusinessTimeConfiguration` ek shared timezone-aware `Clock` provide karta hai. Dashboard isi clock se `businessDate` aur daily query bounds banata hai; checkout bhi isi clock se `billDateTime` set karta hai. Isse dashboard “today” aur naye bills ka local-time interpretation aligned rehta hai.

Bill timestamps abhi `LocalDateTime` hain; timezone column/schema migration introduce nahi hui. Existing persisted data ke saath timezone badalne se historical date interpretation badal sakti hai. Deploy hone ke baad `SMART_RETAIL_BUSINESS_TIME_ZONE` ko bina data audit aur migration/rollout plan ke change na karein.

## 5. Module boundaries aur query flow

```text
DashboardController
  -> verifies shop ownership
  -> DashboardService
       -> BillingService: daily metrics, top sellers, latest bill summaries
       -> ProductService: inventory summary and current product names
  -> DashboardResponse
```

- `DashboardController` thin HTTP/auth boundary hai.
- `DashboardServiceImpl` business date window calculate karke feature modules ke read-only service contracts compose karta hai.
- Analytics module Billing ya Product repositories ko directly call nahi karta.
- Billing aggregates SQL/repository queries se bante hain; product inventory projection shop-scoped hai. Sales ranking ke product IDs se current product names batch mein resolve hote hain.
- Dashboard response DTOs use karta hai, JPA entity graphs expose nahi karta.
- Service read-only transaction mein hai. V1 mein caching nahi hai; dashboard load par required summary queries run hoti hain.

Relevant implementation:

- `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/controller/DashboardController.java`
- `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/service/impl/DashboardServiceImpl.java`
- `backend/src/main/java/com/smart_ai_retail_platform/backend/analytics/dto/DashboardResponse.java`
- `backend/src/main/java/com/smart_ai_retail_platform/backend/config/BusinessTimeConfiguration.java`
- Billing read contracts: `backend/src/main/java/com/smart_ai_retail_platform/backend/billing/service/BillingService.java`
- Inventory read contract: `backend/src/main/java/com/smart_ai_retail_platform/backend/product/service/ProductService.java`

## 6. Validation aur tests

`DashboardControllerTest` H2 test profile par end-to-end HTTP flow verify karta hai:

- known bill/customer data se daily paid metrics aur top sellers;
- configured business-day boundary;
- product status/quantity ke hisaab se total aur low-stock counts;
- recent bill summaries;
- empty shop response;
- doosre owner ke shop ka access denial.

Dashboard implementation ke baad full backend suite **46 tests, 0 failures** ke saath pass hui. Run:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml test
```

## 7. V1 scope aur follow-up

- Endpoint dashboard summary deta hai; date-range analytics, charts/export, caching, and configurable per-product low-stock threshold scope mein nahi hain.
- Low-stock threshold global V1 constant `5` hai.
- Product names top-seller list mein current product record se aate hain. Agar future mein product rename ke baad historical dashboard labels ko sale-time naam dikhana ho, to billing snapshot aggregation/contract ko alag se design karna padega.
- Frontend dashboard ab completed backend contract ko consume karne wala next planned phase hai.
