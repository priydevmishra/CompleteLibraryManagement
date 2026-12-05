package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.CategoryDTO;
import com.example.LibraryManagement.librarymanagement.Entity.Category;
import com.example.LibraryManagement.librarymanagement.Repository.BookRepository;
import com.example.LibraryManagement.librarymanagement.Repository.CategoryRepository;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class CategoryService {

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private ModelMapper mapper;

    @Autowired
    private StorageService storageService;

    @CacheEvict(value = {
            "allCategories", "categoryById", "countCategories", "topCategories"
    }, allEntries = true)
    public CategoryDTO createCategory(CategoryDTO dto, MultipartFile coverPhoto) {
        Category category = mapper.map(dto, Category.class);
        Category saved = categoryRepository.save(category);
        if (coverPhoto != null && !coverPhoto.isEmpty()) {
            String url = storageService.uploadCategoryPhoto(coverPhoto, saved.getId());
            saved.setCategoryPhoto(url);
            categoryRepository.save(saved);
        }
        return toDto(saved);
    }

    @CacheEvict(value = {
            "allCategories", "categoryById", "countCategories", "topCategories"
    }, allEntries = true)
    public Map<String, Object> deleteCoverPhoto(Long categoryId){
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category","Id",categoryId.toString()));

        if (category.getCategoryPhoto() != null) {
            storageService.deletePhoto(category.getCategoryPhoto());
        }
        category.setCategoryPhoto(null);
        categoryRepository.save(category);
        return Map.of("message","Cover Photo deleted Successfully","success",true);
    }

    @Cacheable(value = "allCategories")
    public List<CategoryDTO> getAllCategories() {
        return categoryRepository.findAll()
                .stream()
                .map(cat -> toDto(cat))
                .collect(Collectors.toList());
    }

    @Cacheable(value = "categoryById", key = "#id")
    public CategoryDTO getCategoryById(Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category","Id",id.toString()));
        return toDto(category);
    }

    @CacheEvict(value = {
            "allCategories", "categoryById", "countCategories", "topCategories"
    }, allEntries = true)
    public CategoryDTO updateCategory(Long id, CategoryDTO dto, MultipartFile coverPhoto) {

        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category","Id",id.toString()));

        cat.setName(dto.getName());
        cat.setDescription(dto.getDescription());

        if (coverPhoto != null && !coverPhoto.isEmpty()) {
            String previousPhoto = cat.getCategoryPhoto();
            String url = storageService.uploadCategoryPhoto(coverPhoto, id);
            cat.setCategoryPhoto(url);
            storageService.deletePhoto(previousPhoto);
        }

        Category saved = categoryRepository.save(cat);
        return toDto(saved);
    }

    @CacheEvict(value = {
            "allCategories", "categoryById", "countCategories", "topCategories"
    }, allEntries = true)
    @Transactional
    public Map<String, Object> deleteCategory(Long id) {

        Category cat = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category","Id",id.toString()));

        // Never delete books (and their issue history) together with a category.
        long bookCount = bookRepository.countByCategory_Id(id);
        if (bookCount > 0) {
            throw new ConflictException("Category still has " + bookCount
                    + " book(s). Move or delete them before deleting the category.");
        }

        String photo = cat.getCategoryPhoto();
        categoryRepository.delete(cat);
        categoryRepository.flush();      // make sure the DB delete worked before removing the image
        storageService.deletePhoto(photo);

        return Map.of("message","Category deleted successfully", "success", true);
    }

    // Books of a category: GET /api/v1/books?categoryId={id}

    @Cacheable(value = "countCategories")
    public long countCategories() {
        return categoryRepository.count();
    }

    @Cacheable(value = "topCategories")
    public List<CategoryDTO> getTop5Categories() {
        // Collectors.toList(): the immutable list from .toList() can't be read back from the Redis cache
        return categoryRepository.getTopCategories()
                .stream()
                .map(c -> toDto(c))
                .collect(Collectors.toList());
    }

    // The photo is stored as a plain S3 URL; the bucket is private, so hand out a signed link.
    private CategoryDTO toDto(Category category) {
        CategoryDTO dto = mapper.map(category, CategoryDTO.class);
        dto.setCategoryPhoto(storageService.signedUrl(dto.getCategoryPhoto()));
        return dto;
    }
}
