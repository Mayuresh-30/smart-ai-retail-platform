package com.smart_ai_retail_platform.backend.product.service.impl;

import com.smart_ai_retail_platform.backend.category.entity.Category;
import com.smart_ai_retail_platform.backend.category.service.CategoryService;
import com.smart_ai_retail_platform.backend.common.exception.ShopNotFoundException;
import com.smart_ai_retail_platform.backend.product.dto.CreateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.ProductDashboardInventory;
import com.smart_ai_retail_platform.backend.product.dto.ProductResponse;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStatusRequest;
import com.smart_ai_retail_platform.backend.product.dto.UpdateProductStockRequest;
import com.smart_ai_retail_platform.backend.product.entity.Product;
import com.smart_ai_retail_platform.backend.product.entity.ProductStatus;
import com.smart_ai_retail_platform.backend.product.exception.ProductConflictException;
import com.smart_ai_retail_platform.backend.product.exception.ProductNotFoundException;
import com.smart_ai_retail_platform.backend.product.mapper.ProductMapper;
import com.smart_ai_retail_platform.backend.product.repository.ProductRepository;
import com.smart_ai_retail_platform.backend.product.service.ProductHistoryChecker;
import com.smart_ai_retail_platform.backend.product.service.ProductService;
import com.smart_ai_retail_platform.backend.shop.entity.Shop;
import com.smart_ai_retail_platform.backend.shop.repository.ShopRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final ShopRepository shopRepository;
    private final CategoryService categoryService;
    private final ProductMapper productMapper;
    private final EntityManager entityManager;
    private final ProductHistoryChecker productHistoryChecker;

    @Override
    @Transactional
    public ProductResponse createProduct(Long shopId, CreateProductRequest request) {
        Shop shop = getShop(shopId);
        Category category = getCategoryReference(shopId, request.getCategoryId());
        String name = normalizeName(request.getName());

        Product product = productMapper.toEntity(request);
        product.setName(name);
        product.setShop(shop);
        product.setCategory(category);
        product.setCategoryId(request.getCategoryId());
        product.setStatus(statusForQuantity(request.getQuantity()));

        return productMapper.toResponse(productRepository.save(product));
    }

    @Override
    public ProductResponse getProduct(Long shopId, Long productId) {
        return productMapper.toResponse(findProduct(shopId, productId));
    }

    @Override
    public Page<ProductResponse> getProducts(
            Long shopId,
            String query,
            Long categoryId,
            Pageable pageable
    ) {
        getShop(shopId);
        if (categoryId != null) {
            categoryService.getCategory(shopId, categoryId);
        }

        String normalizedQuery = query == null || query.isBlank() ? null : query.trim();
        return productRepository.searchProducts(shopId, normalizedQuery, categoryId, pageable)
                .map(productMapper::toResponse);
    }

    @Override
    @Transactional
    public ProductResponse updateProduct(
            Long shopId,
            Long productId,
            UpdateProductRequest request
    ) {
        getShop(shopId);
        Product product = findProductForUpdate(shopId, productId);
        Category category = getCategoryReference(shopId, request.getCategoryId());

        productMapper.updateEntity(request, product);
        product.setName(normalizeName(request.getName()));
        product.setCategory(category);
        product.setCategoryId(request.getCategoryId());

        return productMapper.toResponse(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductResponse updateStock(
            Long shopId,
            Long productId,
            UpdateProductStockRequest request
    ) {
        Product product = findProductForUpdate(shopId, productId);
        product.setQuantity(request.getQuantity());
        if (product.getStatus() != ProductStatus.DISCONTINUED) {
            product.setStatus(statusForQuantity(request.getQuantity()));
        }

        return productMapper.toResponse(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductResponse updateStatus(
            Long shopId,
            Long productId,
            UpdateProductStatusRequest request
    ) {
        Product product = findProductForUpdate(shopId, productId);
        ProductStatus requestedStatus = request.getStatus();

        if (requestedStatus == ProductStatus.OUT_OF_STOCK) {
            throw new ProductConflictException(
                    "OUT_OF_STOCK is determined by the product quantity"
            );
        }
        if (requestedStatus == ProductStatus.ACTIVE && product.getQuantity() == 0) {
            throw new ProductConflictException(
                    "A product must have stock before it can be activated"
            );
        }

        product.setStatus(requestedStatus);
        return productMapper.toResponse(productRepository.save(product));
    }

    @Override
    @Transactional
    public void deleteProduct(Long shopId, Long productId) {
        Product product = findProductForUpdate(shopId, productId);
        if (productHistoryChecker.isReferencedByBill(productId)) {
            throw new ProductConflictException(
                    "Product cannot be deleted because it is referenced by bill history"
            );
        }
        productRepository.delete(product);
    }

    @Override
    @Transactional
    public void reduceStock(Long shopId, Long productId, int quantity) {
        decreaseStock(shopId, productId, quantity);
    }

    @Override
    @Transactional
    public ProductResponse reduceStockForSale(Long shopId, Long productId, int quantity) {
        return decreaseStock(shopId, productId, quantity);
    }

    @Override
    public ProductDashboardInventory getDashboardInventory(
            Long shopId,
            int lowStockThreshold,
            int lowStockLimit
    ) {
        if (lowStockThreshold < 0 || lowStockLimit < 1) {
            throw new IllegalArgumentException("Dashboard inventory bounds must be positive");
        }
        getShop(shopId);
        List<ProductStatus> sellableStatuses = List.of(
                ProductStatus.ACTIVE,
                ProductStatus.OUT_OF_STOCK
        );
        long totalProducts = productRepository.countByShopIdAndStatusIn(
                shopId,
                sellableStatuses
        );
        long lowStockProductCount = productRepository
                .countByShopIdAndStatusInAndQuantityLessThanEqual(
                        shopId,
                        sellableStatuses,
                        lowStockThreshold
                );
        List<ProductResponse> lowStockProducts = productRepository
                .findByShopIdAndStatusInAndQuantityLessThanEqual(
                        shopId,
                        sellableStatuses,
                        lowStockThreshold,
                        PageRequest.of(
                                0,
                                lowStockLimit,
                                Sort.by(
                                        Sort.Order.asc("quantity"),
                                        Sort.Order.asc("id")
                                )
                        )
                )
                .stream()
                .map(productMapper::toResponse)
                .toList();
        return new ProductDashboardInventory(
                totalProducts,
                lowStockProductCount,
                lowStockProducts
        );
    }

    @Override
    public List<ProductResponse> getProductsByIds(Long shopId, List<Long> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        getShop(shopId);
        return productRepository.findByShopIdAndIdIn(shopId, productIds)
                .stream()
                .map(productMapper::toResponse)
                .toList();
    }

    private ProductResponse decreaseStock(Long shopId, Long productId, int quantity) {
        if (quantity <= 0) {
            throw new ProductConflictException("Stock reduction quantity must be positive");
        }

        Product product = findProductForUpdate(shopId, productId);
        if (product.getStatus() != ProductStatus.ACTIVE || product.getQuantity() < quantity) {
            throw new ProductConflictException("Insufficient stock for product: " + productId);
        }

        int remainingQuantity = product.getQuantity() - quantity;
        product.setQuantity(remainingQuantity);
        product.setStatus(statusForQuantity(remainingQuantity));
        return productMapper.toResponse(productRepository.save(product));
    }

    private Shop getShop(Long shopId) {
        return shopRepository.findById(shopId)
                .orElseThrow(() -> new ShopNotFoundException(shopId));
    }

    private Category getCategoryReference(Long shopId, Long categoryId) {
        categoryService.getCategory(shopId, categoryId);
        return entityManager.getReference(Category.class, categoryId);
    }

    private Product findProduct(Long shopId, Long productId) {
        return productRepository.findByIdAndShopId(productId, shopId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    private Product findProductForUpdate(Long shopId, Long productId) {
        return productRepository.findByIdAndShopIdForUpdate(productId, shopId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    private ProductStatus statusForQuantity(int quantity) {
        return quantity == 0 ? ProductStatus.OUT_OF_STOCK : ProductStatus.ACTIVE;
    }

    private String normalizeName(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }
}
