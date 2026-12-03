package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.CategoryDTO;
import com.example.LibraryManagement.librarymanagement.Service.CategoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

// Books of a category: GET /api/v1/books?categoryId={id}
@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    @Autowired
    private CategoryService categoryService;

    // ---------------- ANY LOGGED-IN USER ----------------

    @GetMapping
    public ResponseEntity<List<CategoryDTO>> getAllCategories() {
        return ResponseEntity.ok(categoryService.getAllCategories());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CategoryDTO> getCategory(@PathVariable Long id) {
        return ResponseEntity.ok(categoryService.getCategoryById(id));
    }

    @GetMapping("/count")
    public ResponseEntity<Map<String, Object>> countCategories() {
        return ResponseEntity.ok(Map.of("count", categoryService.countCategories(), "success", true));
    }

    // ---------------- PUBLIC (no login) ----------------

    @GetMapping("/top")
    public ResponseEntity<List<CategoryDTO>> getTopCategories() {
        return ResponseEntity.ok(categoryService.getTop5Categories());
    }

    // ---------------- ADMIN ONLY ----------------

    // multipart: part "category" = JSON, part "cover" = image (optional)
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CategoryDTO> createCategory(
            @RequestPart("category") CategoryDTO category,
            @RequestPart(value = "cover", required = false) MultipartFile cover) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categoryService.createCategory(category, cover));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CategoryDTO> updateCategory(
            @PathVariable Long id,
            @RequestPart("category") CategoryDTO category,
            @RequestPart(value = "cover", required = false) MultipartFile cover) {
        return ResponseEntity.ok(categoryService.updateCategory(id, category, cover));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteCategory(@PathVariable Long id) {
        return ResponseEntity.ok(categoryService.deleteCategory(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}/cover")
    public ResponseEntity<Map<String, Object>> deleteCoverPhoto(@PathVariable Long id){
        return ResponseEntity.ok(categoryService.deleteCoverPhoto(id));
    }
}
