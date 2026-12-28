package com.smart_ai_retail_platform.backend.category.service.impl;

import com.smart_ai_retail_platform.backend.category.dto.CategoryRequest;
import com.smart_ai_retail_platform.backend.category.dto.CategoryResponse;
import com.smart_ai_retail_platform.backend.category.dto.CategoryUpdateRequest;
import com.smart_ai_retail_platform.backend.category.entity.Category;
import com.smart_ai_retail_platform.backend.category.exception.CategoryAlreadyExistsException;
import com.smart_ai_retail_platform.backend.category.exception.CategoryInUseException;
import com.smart_ai_retail_platform.backend.category.exception.CategoryNotFoundException;
import com.smart_ai_retail_platform.backend.category.mapper.CategoryMapper;
import com.smart_ai_retail_platform.backend.category.repository.CategoryRepository;
import com.smart_ai_retail_platform.backend.category.service.CategoryService;
import com.smart_ai_retail_platform.backend.category.service.CategoryUsageChecker;
import com.smart_ai_retail_platform.backend.common.exception.ShopNotFoundException;
import com.smart_ai_retail_platform.backend.shop.entity.Shop;
import com.smart_ai_retail_platform.backend.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ShopRepository shopRepository;
    private final CategoryMapper categoryMapper;
    private final CategoryUsageChecker categoryUsageChecker;

    @Override
    @Transactional
    public CategoryResponse createCategory(Long shopId, CategoryRequest request) {
        Shop shop = getShop(shopId);
        String name = normalizeDisplayName(request.getName());
        String normalizedName = normalizeName(name);

        if (categoryRepository.existsByShopIdAndNormalizedName(shopId, normalizedName)) {
            throw new CategoryAlreadyExistsException(name);
        }

        Category category = categoryMapper.toEntity(request);
        category.setName(name);
        category.setNormalizedName(normalizedName);
        category.setShop(shop);

        try {
            return categoryMapper.toResponse(categoryRepository.save(category));
        } catch (DataIntegrityViolationException exception) {
            throw new CategoryAlreadyExistsException(name);
        }
    }

    @Override
    public CategoryResponse getCategory(Long shopId, Long categoryId) {
        return categoryMapper.toResponse(findCategory(shopId, categoryId));
    }

    @Override
    public Page<CategoryResponse> getCategories(Long shopId, Pageable pageable) {
        getShop(shopId);
        return categoryRepository.findAllByShopId(shopId, pageable)
                .map(categoryMapper::toResponse);
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(
            Long shopId,
            Long categoryId,
            CategoryUpdateRequest request
    ) {
        getShop(shopId);
        Category category = findCategory(shopId, categoryId);
        String name = normalizeDisplayName(request.getName());
        String normalizedName = normalizeName(name);

        if (categoryRepository.existsByShopIdAndNormalizedNameAndIdNot(
                shopId,
                normalizedName,
                categoryId
        )) {
            throw new CategoryAlreadyExistsException(name);
        }

        category.setName(name);
        category.setNormalizedName(normalizedName);

        try {
            return categoryMapper.toResponse(categoryRepository.save(category));
        } catch (DataIntegrityViolationException exception) {
            throw new CategoryAlreadyExistsException(name);
        }
    }

    @Override
    @Transactional
    public void deleteCategory(Long shopId, Long categoryId) {
        getShop(shopId);
        Category category = findCategory(shopId, categoryId);
        if (categoryUsageChecker.isCategoryInUse(shopId, categoryId)) {
            throw new CategoryInUseException(categoryId);
        }
        categoryRepository.delete(category);
    }

    private Shop getShop(Long shopId) {
        return shopRepository.findById(shopId)
                .orElseThrow(() -> new ShopNotFoundException(shopId));
    }

    private Category findCategory(Long shopId, Long categoryId) {
        return categoryRepository.findByIdAndShopId(categoryId, shopId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
    }

    private String normalizeDisplayName(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }

    private String normalizeName(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
