package com.smart_ai_retail_platform.backend.product.dto;

import java.util.List;

public record ProductDashboardInventory(
        long totalProducts,
        long lowStockProductCount,
        List<ProductResponse> lowStockProducts
) {
}
