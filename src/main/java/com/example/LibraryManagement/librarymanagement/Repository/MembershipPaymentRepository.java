package com.example.LibraryManagement.librarymanagement.Repository;

import com.example.LibraryManagement.librarymanagement.Entity.MembershipPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface MembershipPaymentRepository extends JpaRepository<MembershipPayment, Long> {

    List<MembershipPayment> findByUser_IdOrderByPeriodStartAsc(UUID userId);

    boolean existsByUser_Id(UUID userId);

    /** Every paid period of every user, for the "fees pending" list (one query instead of one per student). */
    @Query("select p.user.id as userId, p.periodStart as periodStart from MembershipPayment p")
    List<PaidPeriod> findAllPaidPeriods();

    interface PaidPeriod {
        UUID getUserId();
        LocalDate getPeriodStart();
    }
}
