package com.smart_ai_retail_platform.backend.product.service;

import com.smart_ai_retail_platform.backend.product.dto.CreateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.ProductDashboardInventory;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStatusRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStockRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface ProductService {

    ProductResponse createProduct(Long shopId, CreateProductRequest request);

    ProductResponse getProduct(Long shopId, Long productId);

    Page<ProductResponse> getProducts(
            Long shopId,
            String query,
            Long categoryId,
            Pageable pageable
    );

    ProductResponse updateProduct(
            Long shopId,
            Long productId,
            UpdateProductRequest request
    );

    ProductResponse updateStock(
            Long shopId,
            Long productId,
            UpdateProductStockRequest request
    );

    ProductResponse updateStatus(
            Long shopId,
            Long productId,
            UpdateProductStatusRequest request
    );

    void deleteProduct(Long shopId, Long productId);

    void reduceStock(Long shopId, Long productId, int quantity);

    ProductResponse reduceStockForSale(Long shopId, Long productId, int quantity);

    ProductDashboardInventory getDashboardInventory(
            Long shopId,
            int lowStockThreshold,
            int lowStockLimit
    );

    List<ProductResponse> getProductsByIds(Long shopId, List<Long> productIds);
}
