package com.example.LibraryManagement.librarymanagement.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One month of membership fee, paid in cash at the counter.
 * The unique (user, month) pair makes it impossible to record the same month twice.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "membership_payment",
        uniqueConstraints = @UniqueConstraint(name = "uk_membership_user_month", columnNames = {"user_id", "billing_month"}))
public class MembershipPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** The month this payment covers, as yyyy-MM (e.g. 2026-12). */
    @Column(name = "billing_month", nullable = false, length = 7)
    private String month;

    /** Rupees paid for this month (the fee at the time of payment). */
    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private LocalDateTime paidAt;

    /** Email of the admin who took the cash. */
    @Column(nullable = false)
    private String collectedBy;
}
