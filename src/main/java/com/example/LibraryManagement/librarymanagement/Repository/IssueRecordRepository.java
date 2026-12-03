package com.example.LibraryManagement.librarymanagement.Repository;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;


public interface IssueRecordRepository extends JpaRepository<IssueRecord, Long> {

    /**
     * One query behind both GET /api/v1/issues (admin) and GET /api/v1/issues/me (student).
     * Every filter is optional (null = ignore it):
     *   email         - only this user's records (always set for /me)
     *   userId        - only this user's records (admin filter)
     *   bookId        - only records of this book
     *   q             - part of the book title (case-insensitive)
     *   returned      - true = returned, false = still out
     *   dueBefore     - only records due before this date (used for "overdue")
     */
    @Query("""
            SELECT r FROM IssueRecord r
            WHERE (:email IS NULL OR r.user.email = :email)
              AND (:userId IS NULL OR r.user.id = :userId)
              AND (:bookId IS NULL OR r.book.id = :bookId)
              AND (:q IS NULL OR LOWER(r.book.title) LIKE LOWER(CONCAT('%', :q, '%')))
              AND (:returned IS NULL OR r.isReturn = :returned)
              AND (:dueBefore IS NULL OR r.dueDate < :dueBefore)
            """)
    Page<IssueRecord> search(@Param("email") String email,
                             @Param("userId") UUID userId,
                             @Param("bookId") Long bookId,
                             @Param("q") String q,
                             @Param("returned") Boolean returned,
                             @Param("dueBefore") LocalDate dueBefore,
                             Pageable pageable);

    // only books that are still out need a "due tomorrow" reminder
    List<IssueRecord> findAllByDueDateAndIsReturnFalse(LocalDate dueDate);

    // a user may hold only one copy of the same book at a time
    boolean existsByUser_IdAndBook_IdAndIsReturnFalse(UUID userId, Long bookId);

    // returned books whose fine is still unpaid; locked so two admins can't record the same cash twice
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM IssueRecord r
            WHERE r.user.id = :userId AND r.isReturn = true AND r.fine > 0 AND r.paidFine = false
            """)
    List<IssueRecord> findUnpaidFinesForUpdate(@Param("userId") UUID userId);

    boolean existsByBook_Id(Long bookId);
    boolean existsByUser_Id(UUID userId);

    // Locks the record so the same book can't be returned twice by two parallel requests.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM IssueRecord r WHERE r.id = :id")
    Optional<IssueRecord> findByIdForUpdate(@Param("id") Long id);
}
