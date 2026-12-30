package com.smart_ai_retail_platform.backend.billing.dto;

import com.smart_ai_retail_platform.backend.billing.entity.BillStatus;
import com.smart_ai_retail_platform.backend.billing.entity.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class BillResponse {

    private Long id;
    private String billNumber;
    private Long shopId;
    private Long customerId;
    private LocalDateTime billDateTime;
    private PaymentMethod paymentMethod;
    private BillStatus status;
    private Integer totalItems;
    private BigDecimal subtotal;
    private BigDecimal grandTotal;
    private List<BillItemResponse> items;
}
