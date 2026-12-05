package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.BookDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.UpdateBookQuantityStockDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SavedBookResponseDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.UpdateBookResponseDTO;
import com.example.LibraryManagement.librarymanagement.Service.BookService;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/books")
public class BookController {

    @Autowired
    private BookService bookService;

    // ---------------- ANY LOGGED-IN USER ----------------

    /**
     * List / search / filter books. All filters are optional and can be combined:
     *   GET /api/v1/books?q=harry&categoryId=3&author=J.K. Rowling&available=true&page=0&size=10&sortBy=title&sortDir=asc
     */
    @GetMapping
    public ResponseEntity<Page<BookDTO>> getBooks(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String author,
            @RequestParam(required = false) Boolean available,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir){
        return ResponseEntity.ok(bookService.searchBooks(q, categoryId, author, available,
                Paging.of(page, size, sortBy, sortDir)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BookDTO> getBookById(@PathVariable Long id){
        return ResponseEntity.ok(bookService.getBookById(id));
    }

    @GetMapping("/{id}/similar")
    public ResponseEntity<List<BookDTO>> getSimilarBooks(@PathVariable Long id){
        return ResponseEntity.ok(bookService.getSimilarBooks(id));
    }

    @GetMapping("/count")
    public ResponseEntity<Map<String,Object>> countTotalBooks(){
        return ResponseEntity.ok(Map.of("count", bookService.countTotalBooks(), "success", true));
    }

    // ---------------- PUBLIC (no login) ----------------

    // most borrowed first
    @GetMapping("/trending")
    public ResponseEntity<Page<BookDTO>> getTrendingBooks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size){
        return ResponseEntity.ok(bookService.trendingBooks(page, size));
    }

    // newest first
    @GetMapping("/recent")
    public ResponseEntity<Page<BookDTO>> recentlyAddedBooks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size){
        return ResponseEntity.ok(bookService.recentlyAddedBooks(page, size));
    }

    // ---------------- ADMIN ONLY ----------------

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/low-stock")
    public ResponseEntity<Page<BookDTO>> getLowStock(
            @RequestParam(defaultValue = "2") int threshold,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "quantity") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir){
        return ResponseEntity.ok(bookService.getLowStock(threshold, Paging.of(page, size, sortBy, sortDir)));
    }

    // multipart: part "book" = JSON, part "cover" = image (optional)
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SavedBookResponseDTO> addBook(
            @RequestPart("book") BookDTO book,
            @RequestPart(value = "cover", required = false) MultipartFile cover){
        return ResponseEntity.status(HttpStatus.CREATED).body(bookService.createBook(book, cover));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SavedBookResponseDTO> updateBook(
            @PathVariable Long id,
            @RequestPart("book") BookDTO book,
            @RequestPart(value = "cover", required = false) MultipartFile cover){
        return ResponseEntity.ok(bookService.updateBook(id, book, cover));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<SavedBookResponseDTO> deleteBook(@PathVariable Long id){
        return ResponseEntity.ok(bookService.deleteBook(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}/cover")
    public ResponseEntity<Map<String, Object>> deleteBookCoverPhoto(@PathVariable Long id){
        return ResponseEntity.ok(bookService.deleteCoverPhoto(id));
    }

    // body: { "quantity": 5 }  (negative to remove copies)
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/stock")
    public ResponseEntity<UpdateBookResponseDTO> updateStock(
            @PathVariable Long id,
            @RequestBody UpdateBookQuantityStockDTO request){
        return ResponseEntity.ok(bookService.updateStock(request, id));
    }
}
