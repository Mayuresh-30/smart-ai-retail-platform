package com.smart_ai_retail_platform.backend.product.controller;

import com.smart_ai_retail_platform.backend.auth.principal.OwnerPrincipal;
import com.smart_ai_retail_platform.backend.common.response.ApiResponse;
import com.smart_ai_retail_platform.backend.product.dto.CreateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStatusRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStockRequest;
import com.smart_ai_retail_platform.backend.product.service.ProductService;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shops/{shopId}/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;
    private final ShopService shopService;

    @PostMapping
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @PathVariable Long shopId,
            @Valid @RequestBody CreateProductRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        ProductResponse response = productService.createProduct(shopId, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new ApiResponse<>(true, "Product Created Successfully", response));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<ApiResponse<ProductResponse>> getProduct(
            @PathVariable Long shopId,
            @PathVariable Long productId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        ProductResponse response = productService.getProduct(shopId, productId);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Product Fetched Successfully", response));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> getProducts(
            @PathVariable Long shopId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long categoryId,
            Pageable pageable,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        Page<ProductResponse> response = productService.getProducts(
                shopId,
                query,
                categoryId,
                pageable
        );
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Products Fetched Successfully", response));
    }

    @PutMapping("/{productId}")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(
            @PathVariable Long shopId,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateProductRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        ProductResponse response = productService.updateProduct(shopId, productId, request);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Product Updated Successfully", response));
    }

    @PatchMapping("/{productId}/stock")
    public ResponseEntity<ApiResponse<ProductResponse>> updateStock(
            @PathVariable Long shopId,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateProductStockRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        ProductResponse response = productService.updateStock(shopId, productId, request);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Product Stock Updated Successfully", response));
    }

    @PatchMapping("/{productId}/status")
    public ResponseEntity<ApiResponse<ProductResponse>> updateStatus(
            @PathVariable Long shopId,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateProductStatusRequest request,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        ProductResponse response = productService.updateStatus(shopId, productId, request);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Product Status Updated Successfully", response));
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(
            @PathVariable Long shopId,
            @PathVariable Long productId,
            @AuthenticationPrincipal OwnerPrincipal principal
    ) {
        shopService.verifyShopBelongsToOwner(shopId, principal.getOwnerId());
        productService.deleteProduct(shopId, productId);
        return ResponseEntity
                .ok(new ApiResponse<>(true, "Product Deleted Successfully", null));
    }
}
