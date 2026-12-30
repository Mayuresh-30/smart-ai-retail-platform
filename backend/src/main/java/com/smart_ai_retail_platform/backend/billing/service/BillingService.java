package com.smart_ai_retail_platform.backend.billing.service;

import com.smart_ai_retail_platform.backend.billing.dto.BillResponse;
import com.smart_ai_retail_platform.backend.billing.dto.BillHistoryFilter;
import com.smart_ai_retail_platform.backend.billing.dto.BillSummaryResponse;
import com.smart_ai_retail_platform.backend.billing.dto.CreateBillRequest;
import org.springframework.data.domain.Page;

public interface BillingService {

    BillResponse createBill(Long shopId, CreateBillRequest request);

    Page<BillSummaryResponse> getBillHistory(Long shopId, BillHistoryFilter filter);

    BillResponse getBill(Long shopId, Long billId);
}
