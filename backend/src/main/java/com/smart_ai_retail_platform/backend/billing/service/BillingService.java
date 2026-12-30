package com.smart_ai_retail_platform.backend.billing.service;

import com.smart_ai_retail_platform.backend.billing.dto.BillResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillHistoryFilter;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillRequest;
import com.smart_ai_retail_platform.backend.billing.dto.DailyBillingMetrics;
import com.smart_ai_retail_platform.backend.billing.dto.ProductSalesSummary;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;

public interface BillingService {

    BillResponse createBill(Long shopId, CreateBillRequest request);

    Page<BillSummaryResponse> getBillHistory(Long shopId, BillHistoryFilter filter);

    BillResponse getBill(Long shopId, Long billId);

    DailyBillingMetrics getDailyMetrics(
            Long shopId,
            LocalDateTime fromDateTime,
            LocalDateTime toDateTimeExclusive
    );

    List<ProductSalesSummary> getTopSellingProducts(
            Long shopId,
            LocalDateTime fromDateTime,
            LocalDateTime toDateTimeExclusive,
            int limit
    );
}
