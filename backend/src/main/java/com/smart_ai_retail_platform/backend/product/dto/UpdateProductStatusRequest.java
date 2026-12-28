package com.smart_ai_retail_platform.backend.product.dto;

import com.smart_ai_retail_platform.backend.product.entity.ProductStatus;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateProductStatusRequest {

    @NotNull(message = "Product status is required")
    private ProductStatus status;
}
