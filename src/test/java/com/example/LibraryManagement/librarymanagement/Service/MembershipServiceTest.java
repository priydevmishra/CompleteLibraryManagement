package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.Entity.MembershipPayment;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.MembershipPaymentRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.YearMonth;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MembershipServiceTest {

    private static final UUID STUDENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");

    @Mock private MembershipPaymentRepository paymentRepository;
    @Mock private UserRepository userRepository;

    private final List<MembershipPayment> stored = new ArrayList<>();
    private MembershipService service;
    private User student;
    private YearMonth now;

    @BeforeEach
    void setUp() {
        service = new MembershipService(100, "", "Asia/Kolkata", paymentRepository, userRepository);
        now = service.currentMonth();

        student = new User();
        student.setId(STUDENT_ID);
        student.setName("Asha Rao");
        student.setEmail("asha@test.local");
        student.setRoles(Set.of("ROLE_USER"));
        student.setCreatedAt(now.minusMonths(2).atDay(15).atStartOfDay());   // joined 2 months ago

        when(paymentRepository.findByUser_IdOrderByMonthAsc(STUDENT_ID)).thenAnswer(inv ->
                stored.stream().sorted(Comparator.comparing(MembershipPayment::getMonth)).toList());
        when(paymentRepository.saveAll(anyList())).thenAnswer(inv -> {
            stored.addAll(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(userRepository.findByIdForUpdate(STUDENT_ID)).thenReturn(Optional.of(student));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("librarian@test.local", null, "ROLE_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void owesEveryMonthFromJoiningUpToThisMonth() {
        MembershipService.Dues dues = service.duesOf(student);

        assertThat(dues.months()).containsExactly(now.minusMonths(2), now.minusMonths(1), now);
        assertThat(dues.amount()).isEqualTo(300);
    }

    @Test
    void paidMonthsAreNotOwed() {
        paid(now.minusMonths(1));

        assertThat(service.duesOf(student).months()).containsExactly(now.minusMonths(2), now);
    }

    @Test
    void startMonthLimitsHowFarBackFeesGo() {
        service = new MembershipService(100, now.toString(), "Asia/Kolkata", paymentRepository, userRepository);

        assertThat(service.duesOf(student).months()).containsExactly(now);
    }

    @Test
    void accountsWithoutCreatedAtStartPayingThisMonth() {
        student.setCreatedAt(null);

        assertThat(service.duesOf(student).months()).containsExactly(now);
    }

    @Test
    void adminsAndZeroFeeOweNothing() {
        User admin = new User();
        admin.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
        assertThat(service.duesOf(admin)).isEqualTo(MembershipService.Dues.NONE);

        MembershipService off = new MembershipService(0, "", "Asia/Kolkata", paymentRepository, userRepository);
        assertThat(off.duesOf(student)).isEqualTo(MembershipService.Dues.NONE);
    }

    @Test
    void collectWithoutMonthsTakesEverythingDue() {
        Map<String, Object> result = service.collect(STUDENT_ID, null);

        assertThat(result).containsEntry("amountCollected", 300L)
                .containsEntry("collectedBy", "librarian@test.local")
                .containsEntry("paidUntil", now.toString());
        assertThat(stored).extracting(MembershipPayment::getMonth)
                .containsExactly(now.minusMonths(2).toString(), now.minusMonths(1).toString(), now.toString());
        assertThat(service.duesOf(student).amount()).isZero();
    }

    @Test
    void partialPaymentClearsOldestMonthsFirst() {
        service.collect(STUDENT_ID, 1);

        assertThat(stored).extracting(MembershipPayment::getMonth).containsExactly(now.minusMonths(2).toString());
    }

    @Test
    void extraMonthsArePaidInAdvance() {
        service.collect(STUDENT_ID, 5);

        assertThat(stored).extracting(MembershipPayment::getMonth).containsExactly(
                now.minusMonths(2).toString(), now.minusMonths(1).toString(), now.toString(),
                now.plusMonths(1).toString(), now.plusMonths(2).toString());

        // the next advance payment continues after the last paid month
        service.collect(STUDENT_ID, 1);
        assertThat(stored.get(stored.size() - 1).getMonth()).isEqualTo(now.plusMonths(3).toString());
    }

    @Test
    void nothingDueWithoutMonthsIs409() {
        service.collect(STUDENT_ID, null);

        assertThatThrownBy(() -> service.collect(STUDENT_ID, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Nothing is due");
    }

    @Test
    void invalidRequestsAreRejected() {
        assertThatThrownBy(() -> service.collect(STUDENT_ID, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.collect(STUDENT_ID, 3 + MembershipService.MAX_ADVANCE_MONTHS + 1))
                .isInstanceOf(BadRequestException.class);

        student.setRoles(Set.of("ROLE_ADMIN"));
        assertThatThrownBy(() -> service.collect(STUDENT_ID, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("do not pay");
        verify(paymentRepository, never()).saveAll(anyList());
    }

    @Test
    void summaryShowsWhatToCollect() {
        paid(now.minusMonths(2));

        Map<String, Object> summary = service.membershipOfUser(STUDENT_ID);

        assertThat(summary).containsEntry("monthlyFee", 100L)
                .containsEntry("amountDue", 200L)
                .containsEntry("paidUntil", now.minusMonths(2).toString())
                .containsEntry("dueMonths", List.of(now.minusMonths(1).toString(), now.toString()));
    }

    @Test
    void monthRangesReadNaturally() {
        assertThat(MembershipService.describe(List.of(YearMonth.of(2026, 11), YearMonth.of(2026, 12),
                YearMonth.of(2027, 1)))).isEqualTo("Nov 2026 - Jan 2027");
        assertThat(MembershipService.describe(List.of(YearMonth.of(2026, 12)))).isEqualTo("Dec 2026");
        assertThat(MembershipService.describe(List.of(YearMonth.of(2026, 10), YearMonth.of(2026, 12))))
                .isEqualTo("Oct 2026, Dec 2026");
    }

    private void paid(YearMonth month) {
        MembershipPayment p = new MembershipPayment();
        p.setUser(student);
        p.setMonth(month.toString());
        p.setAmount(100);
        stored.add(p);
    }
}
