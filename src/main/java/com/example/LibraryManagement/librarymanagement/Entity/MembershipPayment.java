package com.example.LibraryManagement.librarymanagement.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One month of membership fee, paid in cash at the counter.
 *
 * A "month" is the student's own billing period, counted from the day they joined:
 * joined 17 Jul -> 17 Jul-16 Aug, 17 Aug-16 Sep, ...
 * The unique (user, periodStart) pair makes it impossible to record the same period twice.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "membership_fee_payment",
        uniqueConstraints = @UniqueConstraint(name = "uk_membership_fee_user_period", columnNames = {"user_id", "period_start"}))
public class MembershipPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** First day this payment covers (e.g. 2026-07-17). */
    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    /** Last day this payment covers (e.g. 2026-08-16). */
    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    /** Rupees paid for this period (the fee at the time of payment). */
    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private LocalDateTime paidAt;

    /** Email of the admin who took the cash. */
    @Column(nullable = false)
    private String collectedBy;
}
