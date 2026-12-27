package com.smart_ai_retail_platform.backend.category.service;

import com.smart_ai_retail_platform.backend.category.dto.CategoryRequest;
import com.smart_ai_retail_platform.backend.category.dto.CategoryResponse;
import com.smart_ai_retail_platform.backend.category.dto.CategoryUpdateRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface CategoryService {

    CategoryResponse createCategory(Long shopId, CategoryRequest request);

    CategoryResponse getCategory(Long shopId, Long categoryId);

    Page<CategoryResponse> getCategories(Long shopId, Pageable pageable);

    CategoryResponse updateCategory(
            Long shopId,
            Long categoryId,
            CategoryUpdateRequest request
    );

    void deleteCategory(Long shopId, Long categoryId);
}
