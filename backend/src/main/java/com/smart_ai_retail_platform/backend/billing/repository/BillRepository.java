package com.smart_ai_retail_platform.backend.billing.repository;

import com.smart_ai_retail_platform.backend.billing.entity.Bill;
import com.smart_ai_retail_platform.backend.billing.entity.BillStatus;
import com.smart_ai_retail_platform.backend.billing.dto.DailyBillingMetrics;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface BillRepository extends JpaRepository<Bill, Long> {

    @Query("""
            SELECT new com.smart_ai_retail_platform.backend.billing.dto.DailyBillingMetrics(
                SUM(b.grandTotal),
                COUNT(b.id),
                COUNT(DISTINCT b.customer.id)
            )
            FROM Bill b
            WHERE b.shop.id = :shopId
              AND b.status = :status
              AND b.billDateTime >= :fromDateTime
              AND b.billDateTime < :toDateTimeExclusive
            """)
    DailyBillingMetrics getDailyMetrics(
            @Param("shopId") Long shopId,
            @Param("status") BillStatus status,
            @Param("fromDateTime") LocalDateTime fromDateTime,
            @Param("toDateTimeExclusive") LocalDateTime toDateTimeExclusive
    );

    @Query("""
            SELECT DISTINCT b
            FROM Bill b
            LEFT JOIN FETCH b.items items
            LEFT JOIN FETCH items.product
            WHERE b.shop.id = :shopId AND b.id = :billId
            """)
    Optional<Bill> findByShopIdAndIdWithItems(
            @Param("shopId") Long shopId,
            @Param("billId") Long billId
    );

    @Query(
            value = """
                    SELECT b
                    FROM Bill b
                    LEFT JOIN FETCH b.customer customer
                    WHERE b.shop.id = :shopId
                      AND (:billId IS NULL OR b.id = :billId)
                      AND (
                          :customerQuery IS NULL
                          OR (
                              customer IS NOT NULL
                              AND (
                                  LOWER(customer.name) LIKE LOWER(CONCAT('%', :customerQuery, '%'))
                                  OR LOWER(customer.phone) LIKE LOWER(CONCAT('%', :customerQuery, '%'))
                              )
                          )
                      )
                      AND (:fromDateTime IS NULL OR b.billDateTime >= :fromDateTime)
                      AND (:toDateTimeExclusive IS NULL OR b.billDateTime < :toDateTimeExclusive)
                    """,
            countQuery = """
                    SELECT COUNT(b)
                    FROM Bill b
                    LEFT JOIN b.customer customer
                    WHERE b.shop.id = :shopId
                      AND (:billId IS NULL OR b.id = :billId)
                      AND (
                          :customerQuery IS NULL
                          OR (
                              customer IS NOT NULL
                              AND (
                                  LOWER(customer.name) LIKE LOWER(CONCAT('%', :customerQuery, '%'))
                                  OR LOWER(customer.phone) LIKE LOWER(CONCAT('%', :customerQuery, '%'))
                              )
                          )
                      )
                      AND (:fromDateTime IS NULL OR b.billDateTime >= :fromDateTime)
                      AND (:toDateTimeExclusive IS NULL OR b.billDateTime < :toDateTimeExclusive)
                    """
    )
    Page<Bill> searchHistory(
            @Param("shopId") Long shopId,
            @Param("billId") Long billId,
            @Param("customerQuery") String customerQuery,
            @Param("fromDateTime") LocalDateTime fromDateTime,
            @Param("toDateTimeExclusive") LocalDateTime toDateTimeExclusive,
            Pageable pageable
    );
}
