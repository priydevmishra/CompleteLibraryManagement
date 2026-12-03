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

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MembershipServiceTest {

    private static final UUID STUDENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    /** "Today" in most tests: the student joined on 17 July and has been a member for a bit over 2 months. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 20);
    private static final LocalDate JOINED = LocalDate.of(2026, 7, 17);

    @Mock private MembershipPaymentRepository paymentRepository;
    @Mock private UserRepository userRepository;

    private final List<MembershipPayment> stored = new ArrayList<>();
    private MembershipService service;
    private User student;

    @BeforeEach
    void setUp() {
        service = serviceOn(TODAY, 100);

        student = new User();
        student.setId(STUDENT_ID);
        student.setName("Asha Rao");
        student.setEmail("asha@test.local");
        student.setRoles(Set.of("ROLE_USER"));
        student.setJoinedOn(JOINED);

        when(paymentRepository.findByUser_IdOrderByPeriodStartAsc(STUDENT_ID)).thenAnswer(inv ->
                stored.stream().sorted(Comparator.comparing(MembershipPayment::getPeriodStart)).toList());
        when(paymentRepository.existsByUser_Id(STUDENT_ID)).thenAnswer(inv -> !stored.isEmpty());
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

    // ---------------------------------------------------------------- periods

    @Test
    void joinedOn17JulyPaysFor17JulyTo16AugustThenAgainOn17August() {
        assertThat(service.duesAsOf(student, LocalDate.of(2026, 7, 17)).periods())
                .containsExactly(period("2026-07-17", "2026-08-16"));
        assertThat(service.duesAsOf(student, LocalDate.of(2026, 8, 16)).periods()).hasSize(1);   // still the first month

        MembershipService.Dues on17Aug = service.duesAsOf(student, LocalDate.of(2026, 8, 17));
        assertThat(on17Aug.periods()).containsExactly(period("2026-07-17", "2026-08-16"), period("2026-08-17", "2026-09-16"));
        assertThat(on17Aug.amount()).isEqualTo(200);
        assertThat(on17Aug.dueSince()).contains(JOINED);
    }

    @Test
    void joiningOnThe31stPaysOnTheLastDayOfShortMonthsThenOnThe31stAgain() {
        LocalDate jan31 = LocalDate.of(2026, 1, 31);
        assertThat(MembershipService.period(jan31, 0)).isEqualTo(period("2026-01-31", "2026-02-27"));
        assertThat(MembershipService.period(jan31, 1)).isEqualTo(period("2026-02-28", "2026-03-30"));
        assertThat(MembershipService.period(jan31, 2)).isEqualTo(period("2026-03-31", "2026-04-29"));

        assertThat(MembershipService.periodIndex(jan31, LocalDate.of(2026, 2, 27))).isZero();
        assertThat(MembershipService.periodIndex(jan31, LocalDate.of(2026, 2, 28))).isEqualTo(1);
        assertThat(MembershipService.periodIndex(jan31, LocalDate.of(2026, 3, 30))).isEqualTo(1);
        assertThat(MembershipService.periodIndex(jan31, LocalDate.of(2026, 3, 31))).isEqualTo(2);
    }

    @Test
    void periodsFollowEachOtherWithoutGapsForAnyJoiningDay() {
        for (LocalDate joined = LocalDate.of(2026, 1, 1); joined.getYear() == 2026; joined = joined.plusDays(1)) {
            for (int n = 0; n < 14; n++) {
                MembershipService.Period p = MembershipService.period(joined, n);
                assertThat(MembershipService.period(joined, n + 1).start()).isEqualTo(p.end().plusDays(1));
                assertThat(MembershipService.periodIndex(joined, p.start())).isEqualTo(n);
                assertThat(MembershipService.periodIndex(joined, p.end())).isEqualTo(n);
            }
        }
    }

    @Test
    void paidPeriodsAreNotOwed() {
        paid(JOINED.plusMonths(1));

        assertThat(service.duesOf(student).periods()).extracting(MembershipService.Period::start)
                .containsExactly(JOINED, JOINED.plusMonths(2));
    }

    @Test
    void withoutAJoiningDateTheAccountCreationDayIsUsed() {
        student.setJoinedOn(null);
        student.setCreatedAt(LocalDateTime.of(2026, 9, 5, 18, 30));
        assertThat(service.duesOf(student).periods()).containsExactly(period("2026-09-05", "2026-10-04"));

        student.setCreatedAt(null);   // very old accounts: start today
        assertThat(service.duesOf(student).periods()).containsExactly(period("2026-09-20", "2026-10-19"));
    }

    @Test
    void adminsZeroFeeAndFutureJoinersOweNothing() {
        User admin = new User();
        admin.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
        assertThat(service.duesOf(admin)).isEqualTo(MembershipService.Dues.NONE);

        assertThat(serviceOn(TODAY, 0).duesOf(student)).isEqualTo(MembershipService.Dues.NONE);

        student.setJoinedOn(TODAY.plusDays(1));
        assertThat(service.duesOf(student)).isEqualTo(MembershipService.Dues.NONE);
    }

    // ---------------------------------------------------------------- collecting

    @Test
    void collectWithoutMonthsTakesEverythingDue() {
        Map<String, Object> result = service.collect(STUDENT_ID, null);

        assertThat(result).containsEntry("amountCollected", 300L)
                .containsEntry("collectedBy", "librarian@test.local")
                .containsEntry("paidUntil", "2026-10-16")
                .containsEntry("nextDueDate", "2026-10-17")
                .containsEntry("message", "Cash membership fee of ₹300 recorded for 17 Jul - 16 Oct 2026.");
        assertThat(stored).extracting(MembershipPayment::getPeriodStart)
                .containsExactly(JOINED, JOINED.plusMonths(1), JOINED.plusMonths(2));
        assertThat(stored.get(0).getPeriodEnd()).isEqualTo(LocalDate.of(2026, 8, 16));
        assertThat(service.duesOf(student).amount()).isZero();
    }

    @Test
    void partialPaymentClearsOldestPeriodFirst() {
        service.collect(STUDENT_ID, 1);

        assertThat(stored).extracting(MembershipPayment::getPeriodStart).containsExactly(JOINED);
        assertThat(service.duesOf(student).dueSince()).contains(LocalDate.of(2026, 8, 17));
    }

    @Test
    void extraMonthsArePaidInAdvance() {
        service.collect(STUDENT_ID, 5);

        assertThat(stored).extracting(MembershipPayment::getPeriodStart).containsExactly(
                LocalDate.of(2026, 7, 17), LocalDate.of(2026, 8, 17), LocalDate.of(2026, 9, 17),
                LocalDate.of(2026, 10, 17), LocalDate.of(2026, 11, 17));

        // the next advance payment continues after the last paid period
        Map<String, Object> next = service.collect(STUDENT_ID, 1);
        assertThat(stored.get(stored.size() - 1).getPeriodStart()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(next).containsEntry("message", "Cash membership fee of ₹100 recorded for 17 Dec 2026 - 16 Jan 2027.");
    }

    @Test
    void nothingDueWithoutMonthsIs409WithTheNextDueDate() {
        service.collect(STUDENT_ID, null);

        assertThatThrownBy(() -> service.collect(STUDENT_ID, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Nothing is due")
                .hasMessageContaining("2026-10-17");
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

    // ---------------------------------------------------------------- views

    @Test
    void summaryShowsWhatToCollect() {
        paid(JOINED);

        Map<String, Object> summary = service.membershipOfUser(STUDENT_ID);

        assertThat(summary).containsEntry("monthlyFee", 100L)
                .containsEntry("joinedOn", "2026-07-17")
                .containsEntry("currentPeriod", Map.of("start", "2026-09-17", "end", "2026-10-16"))
                .containsEntry("amountDue", 200L)
                .containsEntry("dueSince", "2026-08-17")
                .containsEntry("daysOverdue", 34L)
                .containsEntry("nextDueDate", "2026-08-17")
                .containsEntry("paidUntil", "2026-08-16")
                .containsEntry("canChangeJoinedOn", false)
                .containsEntry("duePeriods", List.of(
                        Map.of("start", "2026-08-17", "end", "2026-09-16"),
                        Map.of("start", "2026-09-17", "end", "2026-10-16")));
    }

    @Test
    void pendingListShowsEveryoneWhoOwesLongestWaitingFirst() {
        User ravi = user("Ravi", LocalDate.of(2026, 9, 10));      // owes since 10 Sep
        User paidUp = user("Paid Up", LocalDate.of(2026, 9, 1));  // paid this month
        User admin = user("Librarian", LocalDate.of(2026, 1, 1));
        admin.setRoles(Set.of("ROLE_ADMIN"));
        student.setLocked(true);                                   // still listed, marked blocked
        when(userRepository.findAll()).thenReturn(List.of(ravi, paidUp, admin, student));
        when(paymentRepository.findAllPaidPeriods()).thenReturn(List.of(paidPeriod(paidUp.getId(), LocalDate.of(2026, 9, 1))));

        Map<String, Object> pending = service.pendingFees();

        assertThat(pending).containsEntry("count", 2).containsEntry("totalDue", 400L).containsEntry("date", "2026-09-20");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) pending.get("students");
        assertThat(rows).extracting(r -> r.get("name")).containsExactly("Asha Rao", "Ravi");
        assertThat(rows.get(0)).containsEntry("dueSince", "2026-07-17").containsEntry("daysOverdue", 65L)
                .containsEntry("periodsDue", 3).containsEntry("blocked", true);
        assertThat(rows.get(1)).containsEntry("amountDue", 100L).containsEntry("daysOverdue", 10L);
    }

    @Test
    void pendingListIsEmptyWhenFeesAreOff() {
        assertThat(serviceOn(TODAY, 0).pendingFees()).containsEntry("count", 0).containsEntry("totalDue", 0L);
        verifyNoInteractions(userRepository);
    }

    // ---------------------------------------------------------------- joining date

    @Test
    void joiningDateMustBeRealistic() {
        assertThat(service.validJoinedOn(null)).isEqualTo(TODAY);
        assertThat(service.validJoinedOn(LocalDate.of(2026, 7, 17))).isEqualTo(JOINED);
        assertThatThrownBy(() -> service.validJoinedOn(TODAY.plusDays(1)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("future");
        assertThatThrownBy(() -> service.validJoinedOn(TODAY.minusYears(1).minusDays(1)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("one year");
    }

    @Test
    void joiningDateCanBeCorrectedUntilTheFirstFeeIsCollected() {
        Map<String, Object> summary = service.changeJoinedOn(STUDENT_ID, LocalDate.of(2026, 9, 1));

        assertThat(student.getJoinedOn()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(summary).containsEntry("amountDue", 100L).containsEntry("canChangeJoinedOn", true);
        verify(userRepository).save(student);

        service.collect(STUDENT_ID, null);
        assertThatThrownBy(() -> service.changeJoinedOn(STUDENT_ID, LocalDate.of(2026, 9, 5)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.changeJoinedOn(STUDENT_ID, null)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rangesReadNaturally() {
        assertThat(MembershipService.describe(List.of(period("2026-07-17", "2026-08-16")))).isEqualTo("17 Jul - 16 Aug 2026");
        assertThat(MembershipService.describe(List.of(period("2026-12-17", "2027-01-16"), period("2027-01-17", "2027-02-16"))))
                .isEqualTo("17 Dec 2026 - 16 Feb 2027");
        assertThat(MembershipService.describe(List.of())).isEmpty();
    }

    // ---------------------------------------------------------------- helpers

    private MembershipService serviceOn(LocalDate today, long fee) {
        Clock clock = Clock.fixed(today.atTime(9, 0).atZone(IST).toInstant(), IST);
        return new MembershipService(fee, clock, paymentRepository, userRepository);
    }

    private static MembershipService.Period period(String start, String end) {
        return new MembershipService.Period(LocalDate.parse(start), LocalDate.parse(end));
    }

    private void paid(LocalDate periodStart) {
        MembershipPayment p = new MembershipPayment();
        p.setUser(student);
        p.setPeriodStart(periodStart);
        p.setPeriodEnd(periodStart.plusMonths(1).minusDays(1));
        p.setAmount(100);
        stored.add(p);
    }

    private static User user(String name, LocalDate joinedOn) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setName(name);
        u.setRoles(Set.of("ROLE_USER"));
        u.setJoinedOn(joinedOn);
        return u;
    }

    private static MembershipPaymentRepository.PaidPeriod paidPeriod(UUID userId, LocalDate start) {
        return new MembershipPaymentRepository.PaidPeriod() {
            public UUID getUserId() { return userId; }
            public LocalDate getPeriodStart() { return start; }
        };
    }
}
