package com.bankhanande.mytransactionapi.category.repository;

import com.bankhanande.mytransactionapi.category.model.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Integer> {

    List<Category> findAllByOrderByNameAsc();

    Optional<Category> findByCode(String code);
}
