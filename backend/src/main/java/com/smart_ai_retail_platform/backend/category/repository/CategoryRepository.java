package com.smart_ai_retail_platform.backend.category.repository;

import com.smart_ai_retail_platform.backend.category.entity.Category;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findByIdAndShopId(Long categoryId, Long shopId);

    Page<Category> findAllByShopId(Long shopId, Pageable pageable);

    boolean existsByShopIdAndNormalizedName(Long shopId, String normalizedName);

    boolean existsByShopIdAndNormalizedNameAndIdNot(
            Long shopId,
            String normalizedName,
            Long categoryId
    );
}
