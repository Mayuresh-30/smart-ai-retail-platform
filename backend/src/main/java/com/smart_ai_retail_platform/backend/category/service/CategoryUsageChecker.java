package com.smart_ai_retail_platform.backend.category.service;

public interface CategoryUsageChecker {

    boolean isCategoryInUse(Long shopId, Long categoryId);
}
