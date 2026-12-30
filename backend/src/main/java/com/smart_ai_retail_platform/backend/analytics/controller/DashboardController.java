package com.smart_ai_retail_platform.backend.analytics.controller;

import com.smart_ai_retail_platform.backend.analytics.dto.DashboardResponse;
import com.smart_ai_retail_platform.backend.analytics.service.DashboardService;
import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.common.response.ApiResponse;
import com.smart_ai_retail_platform.backend.shop.service.ShopService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shops/{shopId}/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;
    private final ShopService shopService;

    @GetMapping
    public ResponseEntity<ApiResponse<DashboardResponse>> getDashboard(
            @PathVariable Long shopId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        DashboardResponse response = dashboardService.getDashboard(shopId);
        return ResponseEntity.ok(new ApiResponse<>(true, "Dashboard Fetched Successfully", response));
    }
}
