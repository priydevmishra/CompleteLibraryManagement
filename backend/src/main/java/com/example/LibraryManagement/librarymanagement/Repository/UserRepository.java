package com.example.LibraryManagement.librarymanagement.Repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Optional;


public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> getUserByEmail(String email);
    Page<User> findByNameContainingIgnoreCase(String name, Pageable pageable);

    // Students page / "Issue a book" picker: match the name or email, or (when digits are typed) the mobile number.
    @Query("""
            SELECT u FROM User u
            WHERE LOWER(u.name) LIKE LOWER(CONCAT('%', :q, '%'))
               OR LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%'))
               OR (:digits IS NOT NULL AND u.mobileNumber LIKE CONCAT('%', :digits, '%'))
            """)
    Page<User> search(@Param("q") String q, @Param("digits") String digits, Pageable pageable);

    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByMobileNumber(String mobileNumber);
    Optional<User> findByMobileNumber(String mobileNumber);   // stored as +91XXXXXXXXXX

    // used at startup to decide whether the first admin must be created
    @Query("SELECT COUNT(u) > 0 FROM User u JOIN u.roles r WHERE r = 'ROLE_ADMIN'")
    boolean anyAdminExists();

    // SELECT ... FOR UPDATE: two admins collecting the same student's fee are processed one after the other
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

}
