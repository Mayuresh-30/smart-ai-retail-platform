package com.smart_ai_retail_platform.backend.billing.repository;

import com.smart_ai_retail_platform.backend.billing.entity.BillItem;
import com.smart_ai_retail_platform.backend.billing.entity.BillStatus;
import com.smart_ai_retail_platform.backend.billing.dto.ProductSalesSummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface BillItemRepository extends JpaRepository<BillItem, Long> {

    boolean existsByProduct_Id(Long productId);

    @Query("""
            SELECT new com.smart_ai_retail_platform.backend.billing.dto.ProductSalesSummary(
                item.product.id,
                SUM(item.quantity)
            )
            FROM BillItem item
            JOIN item.bill bill
            WHERE bill.shop.id = :shopId
              AND bill.status = :status
              AND bill.billDateTime >= :fromDateTime
              AND bill.billDateTime < :toDateTimeExclusive
            GROUP BY item.product.id
            ORDER BY SUM(item.quantity) DESC, item.product.id ASC
            """)
    List<ProductSalesSummary> findTopSellingProducts(
            @Param("shopId") Long shopId,
            @Param("status") BillStatus status,
            @Param("fromDateTime") LocalDateTime fromDateTime,
            @Param("toDateTimeExclusive") LocalDateTime toDateTimeExclusive,
            Pageable pageable
    );
}
