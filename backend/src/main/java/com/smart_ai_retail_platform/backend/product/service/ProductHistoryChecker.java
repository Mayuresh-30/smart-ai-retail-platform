package com.smart_ai_retail_platform.backend.product.service;

public interface ProductHistoryChecker {

    boolean isReferencedByBill(Long productId);
}
