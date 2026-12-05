package com.example.LibraryManagement.librarymanagement.Repository;

import com.example.LibraryManagement.librarymanagement.Entity.Book;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BookRepository extends JpaRepository<Book, Long> {

    /**
     * One query behind GET /api/v1/books. Every filter is optional (null = ignore it):
     *   q          - part of the title, author name or ISBN (case-insensitive)
     *   categoryId - only books of this category
     *   author     - exact author name (case-insensitive)
     *   available  - true = can be issued now, false = not available
     */
    @Query("""
            SELECT b FROM Book b
            WHERE (:q IS NULL
                   OR LOWER(b.title) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.authorName) LIKE LOWER(CONCAT('%', :q, '%'))
                   OR LOWER(b.isbn) LIKE LOWER(CONCAT('%', :q, '%')))
              AND (:categoryId IS NULL OR b.category.id = :categoryId)
              AND (:author IS NULL OR LOWER(b.authorName) = LOWER(:author))
              AND (:available IS NULL OR b.available = :available)
            """)
    Page<Book> search(@Param("q") String q,
                      @Param("categoryId") Long categoryId,
                      @Param("author") String author,
                      @Param("available") Boolean available,
                      Pageable pageable);

    List<Book> findByAuthorName(String authorName);
    List<Book> findByCategory_Id(Long catId);
    long countByCategory_Id(Long catId);
    Page<Book> findByQuantityLessThanEqual(int threshold, Pageable pageable);

    // SELECT ... FOR UPDATE: while one request is issuing/returning this book, others wait,
    // so two users can never both take the last copy.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Book b WHERE b.id = :id")
    Optional<Book> findByIdForUpdate(@Param("id") Long id);
}
