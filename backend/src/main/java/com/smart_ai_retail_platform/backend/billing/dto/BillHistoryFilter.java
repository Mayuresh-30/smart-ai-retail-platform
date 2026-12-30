package com.smart_ai_retail_platform.backend.billing.dto;

import java.time.LocalDate;

public record BillHistoryFilter(
        String billNumber,
        String customerQuery,
        LocalDate fromDate,
        LocalDate toDate,
        int page,
        int size
) {
}
