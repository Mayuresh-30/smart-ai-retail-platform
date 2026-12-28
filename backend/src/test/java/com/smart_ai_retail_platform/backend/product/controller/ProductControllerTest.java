package com.smart_ai_retail_platform.backend.product.controller;

import com.smart_ai_retail_platform.backend.owner.dto.CreateOwnerRequest;
import com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse;
import com.smart_ai_retail_platform.backend.owner.service.OwnerService;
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
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductControllerTest {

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
    private ProductService productService;

    private Long shopId;
    private Long categoryId;
    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        OwnerResponse owner = createOwner(
                "Product",
                "product.owner@example.com",
                "9200000001"
        );
        shopId = shopService.createShop(owner.getId(), CreateShopRequest.builder()
                .shopName("Product Test Shop")
                .description("Product integration test")
                .address("1 Product Street")
                .build()).getId();
        accessToken = login("product.owner@example.com", PASSWORD);
        categoryId = createCategory(shopId, accessToken, "Groceries");
    }

    @Test
    void createGetUpdateAndDeleteProduct() throws Exception {
        Long productId = createProduct("  Whole   Milk ", categoryId, new BigDecimal("42.50"), 4);

        mockMvc.perform(withToken(
                        get(productPath(productId)),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Whole Milk"))
                .andExpect(jsonPath("$.data.categoryName").value("Groceries"))
                .andExpect(jsonPath("$.data.sellingPrice").value(42.5))
                .andExpect(jsonPath("$.data.quantity").value(4))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        Long updatedCategoryId = createCategory(shopId, accessToken, "Dairy");
        mockMvc.perform(withToken(
                        put(productPath(productId)),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productUpdatePayload(
                                "Fresh Milk",
                                updatedCategoryId,
                                new BigDecimal("45.99")
                        )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Fresh Milk"))
                .andExpect(jsonPath("$.data.categoryName").value("Dairy"))
                .andExpect(jsonPath("$.data.sellingPrice").value(45.99))
                .andExpect(jsonPath("$.data.quantity").value(4));

        mockMvc.perform(withToken(delete(productPath(productId)), accessToken))
                .andExpect(status().isOk());
        mockMvc.perform(withToken(get(productPath(productId)), accessToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void productListSupportsSearchCategoryFilterAndPagination() throws Exception {
        Long beverageCategoryId = createCategory(shopId, accessToken, "Beverages");
        Long bakeryCategoryId = createCategory(shopId, accessToken, "Bakery");
        createProduct("Apple Juice", beverageCategoryId, new BigDecimal("3.25"), 10);
        createProduct("Apple Pie", bakeryCategoryId, new BigDecimal("8.50"), 3);
        createProduct("Banana Chips", categoryId, new BigDecimal("5.00"), 6);

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/products?query=apple&categoryId="
                                + beverageCategoryId + "&page=0&size=1"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].name").value("Apple Juice"))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/products?page=0&size=2"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void productCannotUseCategoryFromAnotherShop() throws Exception {
        OwnerResponse otherOwner = createOwner(
                "Other",
                "other.product.owner@example.com",
                "9200000002"
        );
        Long otherShopId = shopService.createShop(
                otherOwner.getId(),
                CreateShopRequest.builder()
                        .shopName("Other Product Shop")
                        .description("Cross-shop test")
                        .address("2 Product Street")
                        .build()
        ).getId();
        Long otherCategoryId = createCategory(otherShopId, login(
                "other.product.owner@example.com",
                PASSWORD
        ), "Other Category");

        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/products"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productPayload(
                                "Foreign Category Product",
                                otherCategoryId,
                                new BigDecimal("2.00"),
                                2
                        )))
                .andExpect(status().isNotFound());
    }

    @Test
    void productRoutesAreOwnerScoped() throws Exception {
        Long productId = createProduct("Private Product", categoryId, new BigDecimal("5.00"), 2);
        OwnerResponse otherOwner = createOwner(
                "Different",
                "different.product.owner@example.com",
                "9200000003"
        );
        Long otherShopId = shopService.createShop(
                otherOwner.getId(),
                CreateShopRequest.builder()
                        .shopName("Different Product Shop")
                        .description("Owner-scope test")
                        .address("3 Product Street")
                        .build()
        ).getId();
        String otherToken = login("different.product.owner@example.com", PASSWORD);

        mockMvc.perform(withToken(
                        get("/api/shops/" + otherShopId + "/products/" + productId),
                        otherToken
                ))
                .andExpect(status().isNotFound());

        mockMvc.perform(withToken(
                        delete("/api/shops/" + otherShopId + "/products/" + productId),
                        otherToken
                ))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidProductFieldsAreRejected() throws Exception {
        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/products"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productPayload(
                                "No Price",
                                categoryId,
                                BigDecimal.ZERO,
                                2
                        )))
                .andExpect(status().isBadRequest());

        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/products"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productPayload(
                                "Negative Stock",
                                categoryId,
                                new BigDecimal("1.00"),
                                -1
                        )))
                .andExpect(status().isBadRequest());

        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/products"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productPayload(
                                "   ",
                                categoryId,
                                new BigDecimal("1.00"),
                                1
                        )))
                .andExpect(status().isBadRequest());
    }

    @Test
    void stockAndAvailabilityStatusStayConsistent() throws Exception {
        Long productId = createProduct("Stock Item", categoryId, new BigDecimal("7.50"), 3);

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/stock"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(0))
                .andExpect(jsonPath("$.data.status").value("OUT_OF_STOCK"));

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/status"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ACTIVE"}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/stock"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":5}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/status"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DISCONTINUED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISCONTINUED"));

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/stock"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":8}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISCONTINUED"));

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/status"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"OUT_OF_STOCK"}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(withToken(
                        patch(productPath(productId) + "/status"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"UNKNOWN"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void categoryCannotBeDeletedWhileProductsUseIt() throws Exception {
        Long productId = createProduct("Category-bound Product", categoryId, new BigDecimal("4.00"), 1);

        mockMvc.perform(withToken(
                        delete("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                ))
                .andExpect(status().isConflict());

        mockMvc.perform(withToken(delete(productPath(productId)), accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(withToken(
                        delete("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                ))
                .andExpect(status().isOk());
    }

    @Test
    void stockReductionRejectsOversellingAndPreservesQuantity() throws Exception {
        Long productId = createProduct("Limited Stock", categoryId, new BigDecimal("9.00"), 2);

        productService.reduceStock(shopId, productId, 1);
        assertThrows(
                ProductConflictException.class,
                () -> productService.reduceStock(shopId, productId, 2)
        );

        mockMvc.perform(withToken(get(productPath(productId)), accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(1))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        productService.reduceStock(shopId, productId, 1);
        mockMvc.perform(withToken(get(productPath(productId)), accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(0))
                .andExpect(jsonPath("$.data.status").value("OUT_OF_STOCK"));
    }

    private Long createProduct(
            String name,
            Long productCategoryId,
            BigDecimal price,
            int quantity
    ) throws Exception {
        MvcResult result = mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/products"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productPayload(name, productCategoryId, price, quantity)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("data").path("id").asLong();
    }

    private Long createCategory(Long forShopId, String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(withToken(
                        post("/api/shops/" + forShopId + "/categories"),
                        token
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CategoryPayload(name))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("data").path("id").asLong();
    }

    private OwnerResponse createOwner(String firstName, String email, String phone) {
        return ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName(firstName)
                .lastName("Tester")
                .email(email)
                .phone(phone)
                .password(PASSWORD)
                .build());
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

    private String productPayload(
            String name,
            Long productCategoryId,
            BigDecimal price,
            int quantity
    ) throws Exception {
        return objectMapper.writeValueAsString(
                new ProductPayload(name, productCategoryId, price, quantity)
        );
    }

    private String productUpdatePayload(
            String name,
            Long productCategoryId,
            BigDecimal price
    ) throws Exception {
        return objectMapper.writeValueAsString(
                new ProductUpdatePayload(name, productCategoryId, price)
        );
    }

    private String productPath(Long productId) {
        return "/api/shops/" + shopId + "/products/" + productId;
    }

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request,
            String token
    ) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private record CategoryPayload(String name) {
    }

    private record ProductPayload(
            String name,
            Long categoryId,
            BigDecimal sellingPrice,
            int quantity
    ) {
    }

    private record ProductUpdatePayload(
            String name,
            Long categoryId,
            BigDecimal sellingPrice
    ) {
    }

    private record LoginPayload(String email, String password) {
    }
}
