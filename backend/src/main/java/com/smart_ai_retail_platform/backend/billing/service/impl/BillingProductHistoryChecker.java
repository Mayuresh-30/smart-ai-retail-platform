package com.smart_ai_retail_platform.backend.billing.service.impl;

import com.smart_ai_retail_platform.backend.billing.repository.BillItemRepository;
import com.smart_ai_retail_platform.backend.product.service.ProductHistoryChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BillingProductHistoryChecker implements ProductHistoryChecker {

    private final BillItemRepository billItemRepository;

    @Override
    public boolean isReferencedByBill(Long productId) {
        return billItemRepository.existsByProduct_Id(productId);
    }
}
