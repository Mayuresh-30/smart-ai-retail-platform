package com.smart_ai_retail_platform.backend.auth.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smart_ai_retail_platform.backend.owner.dto.CreateOwnerRequest;
import com.smart_ai_retail_platform.backend.owner.service.OwnerService;
import com.smart_ai_retail_platform.backend.shop.dto.CreateShopRequest;
import com.smart_ai_retail_platform.backend.shop.service.ShopService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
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

import java.time.Instant;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthControllerTest {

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
        var owner = createOwner("Mira", "mira.auth@example.com", "9876543210");
        ownerId = owner.getId();
        shopId = shopService.createShop(ownerId, CreateShopRequest.builder()
                .shopName("Mira Auth Shop")
                .description("Authentication integration test")
                .address("1 Test Street")
                .build()).getId();
        accessToken = login("mira.auth@example.com", PASSWORD);
    }

    @Test
    void registrationIsPublicAndLoginReturnsBearerToken() throws Exception {
        mockMvc.perform(post("/api/owners")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "firstName":"Neha",
                                  "lastName":"Test",
                                  "email":"neha.auth@example.com",
                                  "phone":"9000000001",
                                  "password":"AnotherPass123!"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("neha.auth@example.com", "AnotherPass123!")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(900));
    }

    @Test
    void unauthenticatedAndInvalidTokenRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/owners/" + ownerId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), "not.a.valid.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), expiredToken()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), tokenWithoutSession()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), tamperedToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidCredentialsReturnUnauthorized() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("mira.auth@example.com", "WrongPass123!")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void repeatedInvalidCredentialsAreRateLimitedWithoutRevealingAccountState() throws Exception {
        for (int attempt = 0; attempt < 5; attempt++) {
            String ipAddress = "198.51.100." + (attempt + 1);
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("mira.auth@example.com", "WrongPass123!"))
                            .with(request -> {
                                request.setRemoteAddr(ipAddress);
                                return request;
                            }))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid email or password"));
        }

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("mira.auth@example.com", "WrongPass123!"))
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.20");
                            return request;
                        }))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void repeatedAttemptsFromOneIpAreRateLimitedAcrossAccounts() throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("unknown" + attempt + "@example.com", "WrongPass123!"))
                            .with(request -> {
                                request.setRemoteAddr("203.0.113.10");
                                return request;
                            }))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("another.unknown@example.com", "WrongPass123!"))
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.10");
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Too many login attempts. Try again later."));
    }

    @Test
    void logoutRevokesTheCurrentAccessToken() throws Exception {
        mockMvc.perform(withToken(post("/api/auth/logout"), accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutAllRevokesEveryOwnerSession() throws Exception {
        String secondAccessToken = login("mira.auth@example.com", PASSWORD);

        mockMvc.perform(withToken(post("/api/auth/logout-all"), accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), accessToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(withToken(get("/api/owners/" + ownerId), secondAccessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginSetsHttpOnlyRefreshCookieWithoutReturningItInJson() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("mira.auth@example.com", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andReturn();

        String setCookie = result.getResponse().getHeader("Set-Cookie");
        org.junit.jupiter.api.Assertions.assertNotNull(setCookie);
        org.junit.jupiter.api.Assertions.assertTrue(setCookie.contains("refresh_token="));
        org.junit.jupiter.api.Assertions.assertTrue(setCookie.contains("HttpOnly"));
        org.junit.jupiter.api.Assertions.assertTrue(setCookie.contains("SameSite=Strict"));
    }

    @Test
    void refreshRotatesTokenAndRejectsReuseOfOldToken() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("mira.auth@example.com", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        String oldCookie = loginResult.getResponse().getHeader("Set-Cookie");
        String oldRefreshToken = cookieValue(oldCookie);

        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie("refresh_token", oldRefreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andReturn();

        String rotatedCookie = refreshResult.getResponse().getHeader("Set-Cookie");
        String newRefreshToken = cookieValue(rotatedCookie);
        org.junit.jupiter.api.Assertions.assertNotEquals(oldRefreshToken, newRefreshToken);

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie("refresh_token", oldRefreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token is invalid or expired"));

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie("refresh_token", newRefreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesRefreshCookieAndRefreshFails() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("mira.auth@example.com", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        String refreshToken = cookieValue(loginResult.getResponse().getHeader("Set-Cookie"));
        JsonNode loginBody = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String loginAccessToken = loginBody.path("data").path("accessToken").asString();

        mockMvc.perform(withToken(post("/api/auth/logout"), loginAccessToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(new jakarta.servlet.http.Cookie("refresh_token", refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ownerCanAccessOwnRecordsButNotAnotherOwnersRecords() throws Exception {
        var anotherOwner = createOwner("Arun", "arun.auth@example.com", "9000000002");
        Long anotherShopId = shopService.createShop(anotherOwner.getId(), CreateShopRequest.builder()
                .shopName("Arun Auth Shop")
                .description("Other owner test shop")
                .address("2 Test Street")
                .build()).getId();

        mockMvc.perform(withToken(get("/api/owners/" + ownerId), accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("mira.auth@example.com"));

        mockMvc.perform(withToken(get("/api/owners/" + ownerId + "/shop"), accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(shopId));

        mockMvc.perform(withToken(get("/api/owners/" + anotherOwner.getId()), accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(withToken(get("/api/owners/" + anotherOwner.getId() + "/shop"), accessToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(withToken(get("/api/shops/" + shopId + "/customers"), accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(withToken(get("/api/shops/" + anotherShopId + "/customers"), accessToken))
                .andExpect(status().isNotFound());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.path("data").path("accessToken").asString();
    }

    private String loginJson(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(new LoginPayload(email, password));
    }

    private String cookieValue(String setCookie) {
        org.junit.jupiter.api.Assertions.assertNotNull(setCookie);
        String refreshPart = setCookie.split(";", 2)[0];
        return refreshPart.substring(refreshPart.indexOf('=') + 1);
    }

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request,
            String token
    ) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private String expiredToken() {
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="));
        Instant issuedAt = Instant.now().minusSeconds(120);
        return Jwts.builder()
                .subject(ownerId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plusSeconds(60)))
                .signWith(key)
                .compact();
    }

    private String tokenWithoutSession() {
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="));
        Instant issuedAt = Instant.now();
        return Jwts.builder()
                .subject(ownerId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plusSeconds(60)))
                .signWith(key)
                .compact();
    }

    private String tamperedToken() {
        String[] parts = accessToken.split("\\.");
        char lastCharacter = parts[1].charAt(parts[1].length() - 1);
        parts[1] = parts[1].substring(0, parts[1].length() - 1)
                + (lastCharacter == 'A' ? 'B' : 'A');
        return String.join(".", parts);
    }

    private com.smart_ai_retail_platform.backend.owner.dto.OwnerResponse createOwner(
            String firstName,
            String email,
            String phone
    ) {
        return ownerService.createOwner(CreateOwnerRequest.builder()
                .firstName(firstName)
                .lastName("Tester")
                .email(email)
                .phone(phone)
                .password(PASSWORD)
                .build());
    }

    private record LoginPayload(String email, String password) {
    }
}
