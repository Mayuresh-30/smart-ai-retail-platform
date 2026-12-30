package com.smart_ai_retail_platform.backend.billing.controller;

import com.smart_ai_retail_platform.backend.billing.dto.CreateBillItemRequest;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillRequest;
import com.smart_ai_retail_platform.backend.billing.entity.Bill;
import com.smart_ai_retail_platform.backend.billing.repository.BillRepository;
import com.smart_ai_retail_platform.backend.category.dto.CategoryRequest;
import com.smart_ai_retail_platform.backend.category.service.CategoryService;
import com.smart_ai_retail_platform.backend.common.exception.CustomerNotFoundException;
import com.smart_ai_retail_platform.backend.customer.dto.CustomerRequest;
import com.smart_ai_retail_platform.backend.customer.dto.CustomerResponse;
import com.smart_ai_retail_platform.backend.customer.service.CustomerService;
import com.smart_ai_retail_platform.backend.owner.dto.CreateOwnerRequest;
import com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse;
import com.smart_ai_retail_platform.backend.owner.service.OwnerService;
import com.smart_ai_retail_platform.backend.product.dto.CreateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductRequest;
import com.smart_ai_retail_platform.backend.product.exception.ProductConflictException;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BillingControllerTest {

    private static final String PASSWORD = "DemoPass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OwnerService ownerService;

    @Autowired
    private ShopService shopService;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private BillRepository billRepository;

    private Long ownerId;
    private Long shopId;
    private Long categoryId;
    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        OwnerResponse owner = ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName("Billing")
                .lastName("Tester")
                .email("billing." + suffix + "@example.com")
                .phone(uniquePhone(suffix))
                .password(PASSWORD)
                .build());
        ownerId = owner.getId();
        shopId = shopService.createShop(ownerId, CreateShopRequest.builder()
                .shopName("Billing Test Shop " + suffix)
                .description("Billing integration test")
                .address("1 Billing Street")
                .build()).getId();
        categoryId = categoryService.createCategory(shopId, CategoryRequest.builder()
                .name("Checkout Goods")
                .build()).getId();
        accessToken = login("billing." + suffix + "@example.com", PASSWORD);
    }

    @Test
    void createsCashWalkInBillWithSnapshotsAndReducesStock() throws Exception {
        ProductResponse milk = createProduct("Amul Milk", "68.50", 8);
        ProductResponse salt = createProduct("Tata Salt", "28.00", 10);

        MvcResult result = createBill(new BillPayload(
                null,
                List.of(
                        new BillLinePayload(salt.getId(), 2),
                        new BillLinePayload(milk.getId(), 3)
                )
        ))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentMethod").value("CASH"))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.customerId").doesNotExist())
                .andExpect(jsonPath("$.data.totalItems").value(5))
                .andExpect(jsonPath("$.data.subtotal").value(261.5))
                .andExpect(jsonPath("$.data.grandTotal").value(261.5))
                .andExpect(jsonPath("$.data.billNumber").value(org.hamcrest.Matchers.matchesRegex(
                        "BILL-[0-9]{8,}"
                )))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        Long billId = response.path("data").path("id").asLong();
        assertEquals(5, productService.getProduct(shopId, milk.getId()).getQuantity());
        assertEquals(8, productService.getProduct(shopId, salt.getId()).getQuantity());

        productService.updateProduct(
                shopId,
                milk.getId(),
                UpdateProductRequest.builder()
                        .name("Amul Milk Updated")
                        .categoryId(categoryId)
                        .sellingPrice(new BigDecimal("72.00"))
                        .build()
        );
        Bill savedBill = billRepository.findByShopIdAndIdWithItems(shopId, billId).orElseThrow();
        var savedMilkLine = savedBill.getItems().stream()
                .filter(item -> item.getProduct().getId().equals(milk.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("Amul Milk", savedMilkLine.getProductName());
        assertEquals(new BigDecimal("68.50"), savedMilkLine.getPriceAtPurchase());
        assertEquals(new BigDecimal("205.50"), savedMilkLine.getSubtotal());
    }

    @Test
    void createsBillForActiveSavedCustomer() throws Exception {
        ProductResponse product = createProduct("Rice", "100.00", 5);
        CustomerResponse customer = customerService.createCustomer(
                shopId,
                CustomerRequest.builder()
                        .name("Riya Customer")
                        .phone("9444001234")
                        .build()
        );

        createBill(new BillPayload(
                customer.getId(),
                List.of(new BillLinePayload(product.getId(), 1))
        ))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.customerId").value(customer.getId()))
                .andExpect(jsonPath("$.data.grandTotal").value(100.0));
    }

    @Test
    void listsBillsWithPaginationBillNumberCustomerAndDateFilters() throws Exception {
        ProductResponse product = createProduct("History Item", "25.00", 10);
        CustomerResponse customer = customerService.createCustomer(
                shopId,
                CustomerRequest.builder()
                        .name("Riya History Customer")
                        .phone("9444009876")
                        .build()
        );
        Long savedCustomerBillId = billId(createBill(new BillPayload(
                customer.getId(),
                List.of(new BillLinePayload(product.getId(), 1))
        ))
                .andExpect(status().isCreated())
                .andReturn());
        Long walkInBillId = billId(createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(product.getId(), 1))
        ))
                .andExpect(status().isCreated())
                .andReturn());
        LocalDate billDate = billRepository.findById(savedCustomerBillId)
                .orElseThrow()
                .getBillDateTime()
                .toLocalDate();

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("page", "0")
                                .param("size", "1"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(walkInBillId))
                .andExpect(jsonPath("$.data.content[0].items").doesNotExist())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("billNumber", billNumber(savedCustomerBillId)),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(savedCustomerBillId));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("customerQuery", "riya history"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].customerName")
                        .value("Riya History Customer"));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("customerQuery", "9444009876"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].customerId").value(customer.getId()));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("fromDate", billDate.toString())
                                .param("toDate", billDate.toString()),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        String tomorrow = billDate.plusDays(1).toString();
        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("fromDate", tomorrow)
                                .param("toDate", tomorrow),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void billDetailReturnsSaleSnapshotsAndDoesNotExposeAnotherShopsBill() throws Exception {
        ProductResponse product = createProduct("Original History Name", "31.25", 4);
        Long billId = billId(createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(product.getId(), 2))
        ))
                .andExpect(status().isCreated())
                .andReturn());

        productService.updateProduct(
                shopId,
                product.getId(),
                UpdateProductRequest.builder()
                        .name("Updated History Name")
                        .categoryId(categoryId)
                        .sellingPrice(new BigDecimal("45.00"))
                        .build()
        );

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills/" + billId),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.billNumber").value(billNumber(billId)))
                .andExpect(jsonPath("$.data.items[0].productName")
                        .value("Original History Name"))
                .andExpect(jsonPath("$.data.items[0].priceAtPurchase").value(31.25))
                .andExpect(jsonPath("$.data.items[0].subtotal").value(62.5))
                .andExpect(jsonPath("$.data.grandTotal").value(62.5));

        ForeignShop foreignShop = createForeignShop();
        ProductResponse foreignProduct = productService.createProduct(
                foreignShop.shopId(),
                productRequest("Foreign History Item", foreignShop.categoryId(), "12.00", 2)
        );
        String foreignToken = login(foreignShop.email(), PASSWORD);
        MvcResult foreignBillResult = mockMvc.perform(withToken(
                        post("/api/shops/" + foreignShop.shopId() + "/bills"),
                        foreignToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(billPayload(new BillPayload(
                                null,
                                List.of(new BillLinePayload(foreignProduct.getId(), 1))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long foreignBillId = objectMapper.readTree(
                foreignBillResult.getResponse().getContentAsString()
        ).path("data").path("id").asLong();

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills/" + foreignBillId),
                        accessToken
                ))
                .andExpect(status().isNotFound());

        mockMvc.perform(withToken(
                        get("/api/shops/" + foreignShop.shopId() + "/bills"),
                        accessToken
                ))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidBillHistoryFiltersAndPageSize() throws Exception {
        String today = LocalDate.now().toString();
        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("billNumber", "not-a-bill"),
                        accessToken
                ))
                .andExpect(status().isBadRequest());

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("billNumber", "BILL-999999999999999999999999"),
                        accessToken
                ))
                .andExpect(status().isBadRequest());

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("fromDate", today)
                                .param("toDate", LocalDate.now().minusDays(1).toString()),
                        accessToken
                ))
                .andExpect(status().isBadRequest());

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/bills")
                                .param("size", "101"),
                        accessToken
                ))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCheckoutAndRollsBackEarlierStockReductions() throws Exception {
        ProductResponse firstProduct = createProduct("First Item", "10.00", 5);
        ProductResponse insufficientProduct = createProduct("Second Item", "20.00", 1);
        long billsBefore = billRepository.count();

        createBill(new BillPayload(
                null,
                List.of(
                        new BillLinePayload(insufficientProduct.getId(), 2),
                        new BillLinePayload(firstProduct.getId(), 1)
                )
        ))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));

        assertEquals(5, productService.getProduct(shopId, firstProduct.getId()).getQuantity());
        assertEquals(
                1,
                productService.getProduct(shopId, insufficientProduct.getId()).getQuantity()
        );
        assertEquals(billsBefore, billRepository.count());
    }

    @Test
    void rejectsEmptyBillDuplicateProductsAndNonPositiveQuantity() throws Exception {
        ProductResponse product = createProduct("Test Item", "5.00", 5);
        long billsBefore = billRepository.count();

        createBill(new BillPayload(null, List.of()))
                .andExpect(status().isBadRequest());

        createBill(new BillPayload(
                null,
                List.of(
                        new BillLinePayload(product.getId(), 1),
                        new BillLinePayload(product.getId(), 2)
                )
        ))
                .andExpect(status().isConflict());

        createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(product.getId(), 0))
        ))
                .andExpect(status().isBadRequest());

        assertEquals(5, productService.getProduct(shopId, product.getId()).getQuantity());
        assertEquals(billsBefore, billRepository.count());
    }

    @Test
    void acceptsOnlyCashAndRejectsTotalsOutsideDatabasePrecision() throws Exception {
        ProductResponse product = createProduct("Cash Only Item", "10.00", 5);
        createBillRaw("""
                {
                  "customerId": null,
                  "paymentMethod": "UPI",
                  "items": [{"productId": %d, "quantity": 1}]
                }
                """.formatted(product.getId()))
                .andExpect(status().isBadRequest());
        assertEquals(5, productService.getProduct(shopId, product.getId()).getQuantity());

        ProductResponse highValue = productService.createProduct(
                shopId,
                CreateProductRequest.builder()
                        .name("High Value Item")
                        .categoryId(categoryId)
                        .sellingPrice(new BigDecimal("9999999999.99"))
                        .quantity(2)
                        .build()
        );
        createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(highValue.getId(), 2))
        ))
                .andExpect(status().isConflict());
        assertEquals(2, productService.getProduct(shopId, highValue.getId()).getQuantity());
    }

    @Test
    void rejectsForeignProductsAndCustomers() throws Exception {
        ProductResponse ownProduct = createProduct("Own Item", "10.00", 5);
        ForeignShop foreignShop = createForeignShop();
        ProductResponse foreignProduct = productService.createProduct(
                foreignShop.shopId(),
                productRequest(
                        "Foreign Item",
                        foreignShop.categoryId(),
                        "15.00",
                        4
                )
        );
        CustomerResponse foreignCustomer = customerService.createCustomer(
                foreignShop.shopId(),
                CustomerRequest.builder()
                        .name("Foreign Customer")
                        .phone("9555001111")
                        .build()
        );

        createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(foreignProduct.getId(), 1))
        ))
                .andExpect(status().isNotFound());

        createBill(new BillPayload(
                foreignCustomer.getId(),
                List.of(new BillLinePayload(ownProduct.getId(), 1))
        ))
                .andExpect(status().isNotFound());

        assertEquals(5, productService.getProduct(shopId, ownProduct.getId()).getQuantity());
        assertEquals(
                4,
                productService.getProduct(foreignShop.shopId(), foreignProduct.getId()).getQuantity()
        );
        assertThrows(
                CustomerNotFoundException.class,
                () -> customerService.getCustomer(shopId, foreignCustomer.getId())
        );
    }

    @Test
    void inactiveCustomerCannotBeUsedForNewBill() throws Exception {
        ProductResponse product = createProduct("Inactive Customer Item", "9.00", 3);
        CustomerResponse customer = customerService.createCustomer(
                shopId,
                CustomerRequest.builder()
                        .name("Inactive Customer")
                        .phone("9666001111")
                        .build()
        );
        customerService.deactivateCustomer(shopId, customer.getId());

        createBill(new BillPayload(
                customer.getId(),
                List.of(new BillLinePayload(product.getId(), 1))
        ))
                .andExpect(status().isConflict());

        assertEquals(3, productService.getProduct(shopId, product.getId()).getQuantity());
    }

    @Test
    void productWithBillHistoryCannotBeDeleted() throws Exception {
        ProductResponse product = createProduct("Historical Item", "12.00", 3);
        createBill(new BillPayload(
                null,
                List.of(new BillLinePayload(product.getId(), 1))
        ))
                .andExpect(status().isCreated());

        mockMvc.perform(withToken(
                        delete("/api/shops/" + shopId + "/products/" + product.getId()),
                        accessToken
                ))
                .andExpect(status().isConflict());

        assertThrows(
                ProductConflictException.class,
                () -> productService.deleteProduct(shopId, product.getId())
        );
    }

    @Test
    void anotherOwnerCannotCreateBillForThisShop() throws Exception {
        ForeignShop foreignShop = createForeignShop();
        ProductResponse foreignProduct = productService.createProduct(
                foreignShop.shopId(),
                productRequest("Other shop product", foreignShop.categoryId(), "19.00", 4)
        );

        mockMvc.perform(withToken(
                        post("/api/shops/" + foreignShop.shopId() + "/bills"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(billPayload(new BillPayload(
                                null,
                                List.of(new BillLinePayload(foreignProduct.getId(), 1))
                        ))))
                .andExpect(status().isNotFound());

    }

    private ProductResponse createProduct(String name, String price, int quantity) {
        return productService.createProduct(shopId, productRequest(name, price, quantity));
    }

    private CreateProductRequest productRequest(String name, String price, int quantity) {
        return productRequest(name, categoryId, price, quantity);
    }

    private CreateProductRequest productRequest(
            String name,
            Long productCategoryId,
            String price,
            int quantity
    ) {
        return CreateProductRequest.builder()
                .name(name)
                .categoryId(productCategoryId)
                .sellingPrice(new BigDecimal(price))
                .quantity(quantity)
                .build();
    }

    private String uniquePhone(String suffix) {
        long numericSuffix = Long.parseLong(suffix.substring(0, 8), 16) % 100_000_000L;
        return "93" + String.format(Locale.ROOT, "%08d", numericSuffix);
    }

    private ForeignShop createForeignShop() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        OwnerResponse owner = ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName("Foreign")
                .lastName("Owner")
                .email("foreign." + suffix + "@example.com")
                .phone(uniquePhone(suffix))
                .password(PASSWORD)
                .build());
        Long foreignShopId = shopService.createShop(
                owner.getId(),
                CreateShopRequest.builder()
                        .shopName("Foreign Billing Shop " + suffix)
                        .description("Cross-shop billing test")
                        .address("2 Billing Street")
                        .build()
        ).getId();
        Long foreignCategoryId = categoryService.createCategory(
                foreignShopId,
                CategoryRequest.builder().name("Foreign Goods").build()
        ).getId();
        return new ForeignShop(
                foreignShopId,
                owner.getId(),
                foreignCategoryId,
                "foreign." + suffix + "@example.com"
        );
    }

    private org.springframework.test.web.servlet.ResultActions createBill(BillPayload payload)
            throws Exception {
        return createBillRaw(billPayload(payload));
    }

    private org.springframework.test.web.servlet.ResultActions createBillRaw(String payload)
            throws Exception {
        return mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/bills"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload));
    }

    private Long billId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asLong();
    }

    private String billNumber(Long id) {
        return String.format(Locale.ROOT, "BILL-%08d", id);
    }

    private String billPayload(BillPayload payload) throws Exception {
        return objectMapper.writeValueAsString(payload);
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

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request,
            String token
    ) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private record BillPayload(Long customerId, List<BillLinePayload> items) {
    }

    private record BillLinePayload(Long productId, Integer quantity) {
    }

    private record LoginPayload(String email, String password) {
    }

    private record ForeignShop(Long shopId, Long ownerId, Long categoryId, String email) {
    }
}
