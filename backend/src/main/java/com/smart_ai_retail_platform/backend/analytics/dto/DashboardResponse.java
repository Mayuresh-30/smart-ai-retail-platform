package com.smart_ai_retail_platform.backend.analytics.dto;

import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.product.entity.ProductStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DashboardResponse(
        LocalDate businessDate,
        String businessTimeZone,
        BigDecimal todayRevenue,
        long todayBillCount,
        long savedCustomersServed,
        long totalProducts,
        long lowStockProductCount,
        List<LowStockProduct> lowStockProducts,
        List<MostSoldProduct> mostSoldProducts,
        List<BillSummaryResponse> recentBills
) {
    public record LowStockProduct(
            Long productId,
            String productName,
            Integer quantity,
            ProductStatus status
    ) {
    }

    public record MostSoldProduct(
            Long productId,
            String productName,
            Long unitsSold
    ) {
    }
}
