package com.smart_ai_retail_platform.backend.product.service.impl;

import com.smart_ai_retail_platform.backend.category.service.CategoryUsageChecker;
import com.smart_ai_retail_platform.backend.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProductCategoryUsageChecker implements CategoryUsageChecker {

    private final ProductRepository productRepository;

    @Override
    public boolean isCategoryInUse(Long shopId, Long categoryId) {
        return productRepository.existsByShopIdAndCategoryId(shopId, categoryId);
    }
}
