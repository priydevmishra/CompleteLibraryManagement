package com.example.LibraryManagement.librarymanagement.Repository;

import com.example.LibraryManagement.librarymanagement.Entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    @Query("SELECT COUNT(c) FROM Category c")
    long countCategories();

    Optional<Category> findFirstByNameIgnoreCase(String name);

    // native queries likhne ki practice kar le acche se..
    @Query(
            value = "SELECT * FROM categories c ORDER BY (SELECT COUNT(*) FROM book b WHERE b.category_id = c.id) DESC LIMIT 5",
            nativeQuery = true
    )
    List<Category> getTopCategories();
}
