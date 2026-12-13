package com.bankhanande.mytransactionapi.category.controller;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import com.bankhanande.mytransactionapi.category.repository.CategoryRepository;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/categories")
@PreAuthorize("isAuthenticated()")
public class CategoryController {

    private final CategoryRepository repository;

    public CategoryController(CategoryRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<CategoryDto> findAll() {
        return repository.findAllByOrderByNameAsc().stream()
                .map(CategoryDto::from)
                .toList();
    }
}
