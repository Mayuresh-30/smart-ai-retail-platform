package com.smart_ai_retail_platform.backend.product.repository;

import com.smart_ai_retail_platform.backend.product.entity.Product;
import com.smart_ai_retail_platform.backend.product.entity.ProductStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByIdAndShopId(Long productId, Long shopId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM Product p
            WHERE p.id = :productId
              AND p.shop.id = :shopId
            """)
    Optional<Product> findByIdAndShopIdForUpdate(
            @Param("productId") Long productId,
            @Param("shopId") Long shopId
    );

    @Query("""
            SELECT p
            FROM Product p
            WHERE p.shop.id = :shopId
              AND (:query IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%')))
              AND (:categoryId IS NULL OR p.category.id = :categoryId)
            """)
    Page<Product> searchProducts(
            @Param("shopId") Long shopId,
            @Param("query") String query,
            @Param("categoryId") Long categoryId,
            Pageable pageable
    );

    boolean existsByShopIdAndCategoryId(Long shopId, Long categoryId);

    long countByShopIdAndStatusIn(Long shopId, List<ProductStatus> statuses);

    long countByShopIdAndStatusInAndQuantityLessThanEqual(
            Long shopId,
            List<ProductStatus> statuses,
            Integer quantity
    );

    List<Product> findByShopIdAndStatusInAndQuantityLessThanEqual(
            Long shopId,
            List<ProductStatus> statuses,
            Integer quantity,
            Pageable pageable
    );

    List<Product> findByShopIdAndIdIn(Long shopId, List<Long> productIds);
}
