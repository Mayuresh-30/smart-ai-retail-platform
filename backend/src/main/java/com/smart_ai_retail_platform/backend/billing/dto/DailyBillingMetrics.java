package com.smart_ai_retail_platform.backend.billing.dto;

import java.math.BigDecimal;

public record DailyBillingMetrics(
        BigDecimal revenue,
        Long billCount,
        Long savedCustomersServed
) {
}
