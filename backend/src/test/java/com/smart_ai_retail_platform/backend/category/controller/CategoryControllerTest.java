package com.smart_ai_retail_platform.backend.category.controller;

import com.smart_ai_retail_platform.backend.owner.dto.CreateOwnerRequest;
import com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse;
import com.smart_ai_retail_platform.backend.owner.service.OwnerService;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CategoryControllerTest {

    private static final String PASSWORD = "DemoPass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OwnerService ownerService;

    @Autowired
    private ShopService shopService;

    private Long ownerId;
    private Long shopId;
    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        OwnerResponse owner = createOwner(
                "Category",
                "category.owner@example.com",
                "9100000001"
        );
        ownerId = owner.getId();
        shopId = shopService.createShop(ownerId, CreateShopRequest.builder()
                .shopName("Category Test Shop")
                .description("Category integration test")
                .address("1 Category Street")
                .build()).getId();
        accessToken = login("category.owner@example.com", PASSWORD);
    }

    @Test
    void createGetUpdateAndDeleteCategory() throws Exception {
        Long categoryId = createCategory("  Dairy   Products  ");

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Dairy Products"));

        mockMvc.perform(withToken(
                        put("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  Fresh Dairy  "}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Fresh Dairy"));

        mockMvc.perform(withToken(
                        delete("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                ))
                .andExpect(status().isOk());

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/categories/" + categoryId),
                        accessToken
                ))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicateNameInSameShopIsRejectedRegardlessOfWhitespaceOrCase() throws Exception {
        createCategory("Personal Care");

        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/categories"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  personal   care "}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void sameCategoryNameIsAllowedAcrossDifferentShops() throws Exception {
        createCategory("Snacks");

        OwnerResponse anotherOwner = createOwner(
                "Another",
                "another.category.owner@example.com",
                "9100000002"
        );
        Long anotherShopId = shopService.createShop(
                anotherOwner.getId(),
                CreateShopRequest.builder()
                        .shopName("Another Category Shop")
                        .description("Cross-shop category test")
                        .address("2 Category Street")
                        .build()
        ).getId();
        String anotherToken = login("another.category.owner@example.com", PASSWORD);

        mockMvc.perform(withToken(
                        post("/api/shops/" + anotherShopId + "/categories"),
                        anotherToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Snacks"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Snacks"));
    }

    @Test
    void categoryListIsPaginatedAndShopScoped() throws Exception {
        createCategory("Beverages");
        createCategory("Dairy");
        createCategory("Bakery");

        mockMvc.perform(withToken(
                        get("/api/shops/" + shopId + "/categories?page=0&size=2"),
                        accessToken
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void crossOwnerCategoryAccessReturnsNotFound() throws Exception {
        Long categoryId = createCategory("Private Category");

        OwnerResponse anotherOwner = createOwner(
                "Different",
                "different.category.owner@example.com",
                "9100000003"
        );
        Long anotherShopId = shopService.createShop(
                anotherOwner.getId(),
                CreateShopRequest.builder()
                        .shopName("Different Category Shop")
                        .description("Cross-owner category test")
                        .address("3 Category Street")
                        .build()
        ).getId();
        String anotherToken = login("different.category.owner@example.com", PASSWORD);

        mockMvc.perform(withToken(
                        get("/api/shops/" + anotherShopId + "/categories/" + categoryId),
                        anotherToken
                ))
                .andExpect(status().isNotFound());

        mockMvc.perform(withToken(
                        put("/api/shops/" + anotherShopId + "/categories/" + categoryId),
                        anotherToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Stolen Category"}
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(withToken(
                        delete("/api/shops/" + anotherShopId + "/categories/" + categoryId),
                        anotherToken
                ))
                .andExpect(status().isNotFound());
    }

    @Test
    void updatingCategoryToExistingNameIsRejected() throws Exception {
        Long firstCategoryId = createCategory("Vegetables");
        createCategory("Fruits");

        mockMvc.perform(withToken(
                        put("/api/shops/" + shopId + "/categories/" + firstCategoryId),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Fruits"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void blankCategoryNameReturnsBadRequest() throws Exception {
        mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/categories"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    private Long createCategory(String name) throws Exception {
        MvcResult result = mockMvc.perform(withToken(
                        post("/api/shops/" + shopId + "/categories"),
                        accessToken
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CategoryPayload(name)
                        )))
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
                        .content(objectMapper.writeValueAsString(
                                new LoginPayload(email, password)
                        )))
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

    private record CategoryPayload(String name) {
    }

    private record LoginPayload(String email, String password) {
    }
}
