package com.smart_ai_retail_platform.backend.billing.controller;

import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.billing.dto.BillHistoryFilter;
import com.smart_ai_retail_platform.backend.billing.dto.BillResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillRequest;
import com.smart_ai_retail_platform.backend.billing.service.BillingService;
import com.smart_ai_retail_platform.backend.common.response.ApiResponse;
import com.smart_ai_retail_platform.backend.shop.service.ShopService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/shops/{shopId}/bills")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;
    private final ShopService shopService;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<BillSummaryResponse>>> getBillHistory(
            @PathVariable Long shopId,
            @RequestParam(required = false) String billNumber,
            @RequestParam(required = false) String customerQuery,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        BillHistoryFilter filter = new BillHistoryFilter(
                billNumber,
                customerQuery,
                fromDate,
                toDate,
                page,
                size
        );
        Page<BillSummaryResponse> response = billingService.getBillHistory(shopId, filter);
        return ResponseEntity.ok(new ApiResponse<>(true, "Bills Fetched Successfully", response));
    }

    @GetMapping("/{billId}")
    public ResponseEntity<ApiResponse<BillResponse>> getBill(
            @PathVariable Long shopId,
            @PathVariable Long billId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        BillResponse response = billingService.getBill(shopId, billId);
        return ResponseEntity.ok(new ApiResponse<>(true, "Bill Fetched Successfully", response));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<BillResponse>> createBill(
            @PathVariable Long shopId,
            @Valid @RequestBody CreateBillRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        BillResponse response = billingService.createBill(shopId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new ApiResponse<>(true, "Bill Created Successfully", response));
    }
}
