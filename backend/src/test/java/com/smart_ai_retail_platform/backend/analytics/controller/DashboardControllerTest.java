package com.smart_ai_retail_platform.backend.analytics.controller;

import com.smart_ai_retail_platform.backend.billing.entity.Bill;
import com.smart_ai_retail_platform.backend.billing.repository.BillRepository;
import com.smart_ai_retail_platform.backend.category.dto.CategoryRequest;
import com.smart_ai_retail_platform.backend.category.service.CategoryService;
import com.smart_ai_retail_platform.backend.customer.dto.CustomerRequest;
import com.smart_ai_retail_platform.backend.customer.dto.CustomerResponse;
import com.smart_ai_retail_platform.backend.customer.service.CustomerService;
import com.smart_ai_retail_platform.backend.owner.dto.CreateOwnerRequest;
import com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse;
import com.smart_ai_retail_platform.backend.owner.service.OwnerService;
import com.smart_ai_retail_platform.backend.product.dto.CreateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStatusRequest;
import com.smart_ai_retail_platform.backend.product.entity.ProductStatus;
import com.smart_ai_retail_platform.backend.product.service.ProductService;
import com.smart_ai_retail_platform.backend.shop.dto.CreateShopRequest;
import com.smart_ai_retail_platform.backend.shop.service.ShopService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardControllerTest {

    private static final String PASSWORD = "DemoPass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Clock businessClock;

    @Autowired
    private OwnerService ownerService;

    @Autowired
    private ShopService shopService;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private ProductService productService;

    @Autowired
    private BillRepository billRepository;

    private Long ownerId;
    private Long shopId;
    private Long categoryId;
    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String email = "dashboard." + suffix + "@example.com";
        OwnerResponse owner = ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName("Dashboard")
                .lastName("Tester")
                .email(email)
                .phone(uniquePhone(suffix))
                .password(PASSWORD)
                .build());
        ownerId = owner.getId();
        shopId = shopService.createShop(ownerId, CreateShopRequest.builder()
                .shopName("Dashboard Test Shop " + suffix)
                .description("Dashboard integration test")
                .address("1 Dashboard Street")
                .build()).getId();
        categoryId = categoryService.createCategory(shopId, CategoryRequest.builder()
                .name("Dashboard Goods")
                .build()).getId();
        accessToken = login(email, PASSWORD);
    }

    @Test
    void returnsShopScopedDailyMetricsInventoryAndRecentSales() throws Exception {
        ProductResponse milk = createProduct("Milk", "2.00", 20);
        ProductResponse bread = createProduct("Bread", "1.00", 20);
        ProductResponse lowStock = createProduct("Low Stock", "5.00", 5);
        ProductResponse outOfStock = createProduct("Out of Stock", "4.00", 0);
        ProductResponse discontinued = createProduct("Discontinued", "3.00", 2);
        ProductResponse healthy = createProduct("Healthy Stock", "6.00", 6);
        productService.updateStatus(
                shopId,
                discontinued.getId(),
                UpdateProductStatusRequest.builder()
                        .status(ProductStatus.DISCONTINUED)
                        .build()
        );

        CustomerResponse customer = customerService.createCustomer(
                shopId,
                CustomerRequest.builder()
                        .name("Asha Dashboard Customer")
                        .phone("9444012345")
                        .build()
        );
        LocalDate businessDate = LocalDate.now(businessClock);

        Long firstBillId = createBill(customer.getId(), new BillLine(milk.getId(), 2),
                new BillLine(bread.getId(), 1));
        Long secondBillId = createBill(customer.getId(), new BillLine(milk.getId(), 1),
                new BillLine(bread.getId(), 4));
        Long walkInBillId = createBill(null, new BillLine(milk.getId(), 1));
        Long priorDayBillId = createBill(null, new BillLine(milk.getId(), 5));

        setBillDateTime(firstBillId, businessDate.atStartOfDay());
        setBillDateTime(secondBillId, businessDate.atTime(12, 0));
        setBillDateTime(walkInBillId, businessDate.atTime(23, 59, 59));
        setBillDateTime(priorDayBillId, businessDate.minusDays(1).atTime(23, 59, 59));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/dashboard"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.businessDate").value(businessDate.toString()))
                .andExpect(jsonPath("$.data.businessTimeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.data.todayRevenue").value(13.0))
                .andExpect(jsonPath("$.data.todayBillCount").value(3))
                .andExpect(jsonPath("$.data.savedCustomersServed").value(1))
                .andExpect(jsonPath("$.data.totalProducts").value(5))
                .andExpect(jsonPath("$.data.lowStockProductCount").value(2))
                .andExpect(jsonPath("$.data.lowStockProducts.length()").value(2))
                .andExpect(jsonPath("$.data.lowStockProducts[0].productId")
                        .value(outOfStock.getId()))
                .andExpect(jsonPath("$.data.lowStockProducts[1].productId")
                        .value(lowStock.getId()))
                .andExpect(jsonPath("$.data.mostSoldProducts.length()").value(2))
                .andExpect(jsonPath("$.data.mostSoldProducts[0].productId").value(bread.getId()))
                .andExpect(jsonPath("$.data.mostSoldProducts[0].unitsSold").value(5))
                .andExpect(jsonPath("$.data.mostSoldProducts[0].productName").value("Bread"))
                .andExpect(jsonPath("$.data.mostSoldProducts[1].productId").value(milk.getId()))
                .andExpect(jsonPath("$.data.mostSoldProducts[1].unitsSold").value(4))
                .andExpect(jsonPath("$.data.recentBills.length()").value(3))
                .andExpect(jsonPath("$.data.recentBills[0].id").value(walkInBillId))
                .andExpect(jsonPath("$.data.recentBills[1].id").value(secondBillId))
                .andExpect(jsonPath("$.data.recentBills[2].id").value(firstBillId))
                .andExpect(jsonPath("$.data.recentBills[0].items").doesNotExist());

        assertEquals(ProductStatus.ACTIVE, productService.getProduct(shopId, healthy.getId()).getStatus());
    }

    @Test
    void returnsZeroMetricsForEmptyShopAndDeniesOtherOwnersShop() throws Exception {
        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/dashboard"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todayRevenue").value(0))
                .andExpect(jsonPath("$.data.todayBillCount").value(0))
                .andExpect(jsonPath("$.data.savedCustomersServed").value(0))
                .andExpect(jsonPath("$.data.totalProducts").value(0))
                .andExpect(jsonPath("$.data.lowStockProductCount").value(0))
                .andExpect(jsonPath("$.data.lowStockProducts").isEmpty())
                .andExpect(jsonPath("$.data.mostSoldProducts").isEmpty())
                .andExpect(jsonPath("$.data.recentBills").isEmpty());

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        OwnerResponse foreignOwner = ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName("Foreign")
                .lastName("Dashboard")
                .email("foreign.dashboard." + suffix + "@example.com")
                .phone(uniquePhone(suffix))
                .password(PASSWORD)
                .build());
        Long foreignShopId = shopService.createShop(
                foreignOwner.getId(),
                CreateShopRequest.builder()
                        .shopName("Foreign Dashboard Shop")
                        .description("Cross-owner dashboard test")
                        .address("2 Dashboard Street")
                        .build()
        ).getId();

        mockMvc.perform(withToken(
                        get("/api/shops/" + foreignShopId + "/dashboard"),
                        accessToken
                ))
                .andExpect(status().isNotFound());
    }

    private ProductResponse createProduct(String name, String price, int quantity) {
        return productService.createProduct(shopId, CreateProductRequest.builder()
                .name(name)
                .categoryId(categoryId)
                .sellingPrice(new BigDecimal(price))
                .quantity(quantity)
                .build());
    }

    private Long createBill(Long customerId, BillLine... lines) throws Exception {
        List<BillLine> items = List.of(lines);
        String payload = objectMapper.writeValueAsString(new BillPayload(customerId, items));
        MvcResult result = mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/bills"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asLong();
    }

    private void setBillDateTime(Long billId, LocalDateTime dateTime) {
        Bill bill = billRepository.findById(billId).orElseThrow();
        bill.setBillDateTime(dateTime);
        billRepository.saveAndFlush(bill);
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginPayload(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("data").path("accessToken").asText();
    }

    private String uniquePhone(String suffix) {
        long numericSuffix = Long.parseLong(suffix.substring(0, 8), 16) % 100_000_000L;
        return "94" + String.format(Locale.ROOT, "%08d", numericSuffix);
    }

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request,
            String token
    ) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private record BillLine(Long productId, Integer quantity) {
    }

    private record BillPayload(Long customerId, List<BillLine> items) {
    }

    private record LoginPayload(String email, String password) {
    }
}
