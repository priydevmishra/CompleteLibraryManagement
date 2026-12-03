package com.example.LibraryManagement.librarymanagement.Repository;

import com.example.LibraryManagement.librarymanagement.Entity.MembershipPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MembershipPaymentRepository extends JpaRepository<MembershipPayment, Long> {

    List<MembershipPayment> findByUser_IdOrderByMonthAsc(UUID userId);
}
