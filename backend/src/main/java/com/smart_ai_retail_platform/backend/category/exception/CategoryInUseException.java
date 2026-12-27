package com.smart_ai_retail_platform.backend.category.exception;

public class CategoryInUseException extends RuntimeException {

    public CategoryInUseException(Long categoryId) {
        super("Category cannot be deleted because it is in use: " + categoryId);
    }
}
