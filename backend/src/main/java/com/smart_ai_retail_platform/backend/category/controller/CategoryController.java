package com.smart_ai_retail_platform.backend.category.controller;

import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.category.dto.CategoryRequest;
import com.smart_ai_retail_platform.backend.category.dto.CategoryResponse;
import com.smart_ai_retail_platform.backend.category.dto.CategoryUpdateRequest;
import com.smart_ai_retail_platform.backend.category.service.CategoryService;
import com.smart_ai_retail_platform.backend.common.response.ApiResponse;
import com.smart_ai_retail_platform.backend.shop.service.ShopService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shops/{shopId}/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;
    private final ShopService shopService;

    @PostMapping
    public ResponseEntity<ApiResponse<CategoryResponse>> createCategory(
            @PathVariable Long shopId,
            @Valid @RequestBody CategoryRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        CategoryResponse response = categoryService.createCategory(shopId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new ApiResponse<>(true, "Category Created Successfully", response));
    }

    @GetMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<CategoryResponse>> getCategory(
            @PathVariable Long shopId,
            @PathVariable Long categoryId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        CategoryResponse response = categoryService.getCategory(shopId, categoryId);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Category Fetched Successfully", response));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<CategoryResponse>>> getCategories(
            @PathVariable Long shopId,
            Pageable pageable,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        Page<CategoryResponse> response = categoryService.getCategories(shopId, pageable);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Categories Fetched Successfully", response));
    }

    @PutMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<CategoryResponse>> updateCategory(
            @PathVariable Long shopId,
            @PathVariable Long categoryId,
            @Valid @RequestBody CategoryUpdateRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        CategoryResponse response = categoryService.updateCategory(shopId, categoryId, request);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Category Updated Successfully", response));
    }

    @DeleteMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<Void>> deleteCategory(
            @PathVariable Long shopId,
            @PathVariable Long categoryId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        categoryService.deleteCategory(shopId, categoryId);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Category Deleted Successfully", null));
    }
}
