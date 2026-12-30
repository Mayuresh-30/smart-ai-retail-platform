package com.smart_ai_retail_platform.backend.billing.repository;

import com.smart_ai_retail_platform.backend.billing.entity.BillItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillItemRepository extends JpaRepository<BillItem, Long> {

    boolean existsByProduct_Id(Long productId);
}
