package com.example.mytransactionapi.category;

/** The category data the API sends to clients. */
public record CategoryDto(String code, String name) {

    public static CategoryDto from(Category category) {
        return new CategoryDto(category.getCode(), category.getName());
    }
}
