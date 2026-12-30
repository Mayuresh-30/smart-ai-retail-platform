package com.smart_ai_retail_platform.backend.billing.dto;

import com.smart_ai_retail_platform.backend.billing.entity.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CreateBillRequest {

    @Positive(message = "Customer ID must be positive")
    private Long customerId;

    private PaymentMethod paymentMethod;

    @NotEmpty(message = "A bill must contain at least one product")
    @Valid
    private List<CreateBillItemRequest> items;
}
