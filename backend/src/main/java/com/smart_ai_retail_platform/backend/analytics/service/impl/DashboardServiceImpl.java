package com.smart_ai_retail_platform.backend.analytics.service.impl;

import com.smart_ai_retail_platform.backend.analytics.dto.DashboardResponse;
import com.smart_ai_retail_platform.backend.analytics.service.DashboardService;
import com.smart_ai_retail_platform.backend.billing.dto.BillHistoryFilter;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.dto.DailyBillingMetrics;
import com.smart_ai_retail_platform.backend.billing.dto.ProductSalesSummary;
import com.smart_ai_retail_platform.backend.billing.service.BillingService;
import com.smart_ai_retail_platform.backend.product.dto.ProductDashboardInventory;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final int LOW_STOCK_THRESHOLD = 5;
    private static final int LOW_STOCK_DISPLAY_LIMIT = 5;
    private static final int MOST_SOLD_DISPLAY_LIMIT = 5;
    private static final int RECENT_BILL_DISPLAY_LIMIT = 3;

    private final BillingService billingService;
    private final ProductService productService;
    private final Clock businessClock;

    @Override
    public DashboardResponse getDashboard(Long shopId) {
        LocalDate businessDate = LocalDate.now(businessClock);
        LocalDateTime startOfDay = businessDate.atStartOfDay();
        LocalDateTime startOfNextDay = businessDate.plusDays(1).atStartOfDay();

        DailyBillingMetrics sales = billingService.getDailyMetrics(
                shopId,
                startOfDay,
                startOfNextDay
        );
        List<ProductSalesSummary> salesRanking = billingService.getTopSellingProducts(
                shopId,
                startOfDay,
                startOfNextDay,
                MOST_SOLD_DISPLAY_LIMIT
        );
        ProductDashboardInventory inventory = productService.getDashboardInventory(
                shopId,
                LOW_STOCK_THRESHOLD,
                LOW_STOCK_DISPLAY_LIMIT
        );
        List<BillSummaryResponse> recentBills = billingService.getBillHistory(
                        shopId,
                        new BillHistoryFilter(
                                null,
                                null,
                                null,
                                null,
                                0,
                                RECENT_BILL_DISPLAY_LIMIT
                        )
                )
                .getContent();

        Map<Long, ProductResponse> productsById = productService.getProductsByIds(
                        shopId,
                        salesRanking.stream().map(ProductSalesSummary::productId).toList()
                )
                .stream()
                .collect(Collectors.toMap(ProductResponse::getId, Function.identity()));
        List<DashboardResponse.MostSoldProduct> mostSoldProducts = salesRanking.stream()
                .map(sale -> toMostSoldProduct(sale, productsById))
                .toList();
        List<DashboardResponse.LowStockProduct> lowStockProducts =
                inventory.lowStockProducts().stream()
                        .map(product -> new DashboardResponse.LowStockProduct(
                                product.getId(),
                                product.getName(),
                                product.getQuantity(),
                                product.getStatus()
                        ))
                        .toList();

        return new DashboardResponse(
                businessDate,
                businessClock.getZone().getId(),
                sales.revenue() == null ? BigDecimal.ZERO.setScale(2) : sales.revenue(),
                sales.billCount(),
                sales.savedCustomersServed(),
                inventory.totalProducts(),
                inventory.lowStockProductCount(),
                lowStockProducts,
                mostSoldProducts,
                recentBills
        );
    }

    private DashboardResponse.MostSoldProduct toMostSoldProduct(
            ProductSalesSummary sale,
            Map<Long, ProductResponse> productsById
    ) {
        ProductResponse product = productsById.get(sale.productId());
        if (product == null) {
            throw new IllegalStateException(
                    "A sold product was not found in the bill's shop inventory"
            );
        }
        return new DashboardResponse.MostSoldProduct(
                product.getId(),
                product.getName(),
                sale.unitsSold()
        );
    }
}
