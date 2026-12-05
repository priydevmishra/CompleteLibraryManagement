package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FineServiceTest {

    private static final UUID STUDENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000007");

    @Mock private IssueRecordRepository issueRecordRepository;
    @Mock private UserRepository userRepository;

    private FineService fineService;
    private User student;

    @BeforeEach
    void setUp() {
        fineService = new FineService(5, 500, issueRecordRepository, userRepository);
        student = new User();
        student.setId(STUDENT_ID);
        student.setName("Student");
        student.setEmail("student@test.local");
        student.setIssueRecords(new HashSet<>());
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("admin@test.local", null, "ROLE_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void outstandingIsUnpaidPlusRunningButNotPaid() {
        add(returned(1L, 120, false));
        add(returned(2L, 900, true));                // already paid -> ignored
        add(overdue(3L, 10));                        // still out, 10 days late -> ₹50 and growing
        add(onTime(4L));

        assertThat(fineService.outstandingFine(student)).isEqualTo(120 + 50);
    }

    @Test
    void limitIsInclusive() {
        add(returned(1L, 500, false));
        assertThatCode(() -> fineService.checkCanBorrow(student)).doesNotThrowAnyException();

        add(returned(2L, 1, false));
        assertThatThrownBy(() -> fineService.checkCanBorrow(student))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("₹501")
                .hasMessageContaining("₹500 limit");
    }

    @Test
    void summaryTellsTheCounterWhatToCollect() {
        add(returned(1L, 300, false));
        add(overdue(2L, 4));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        Map<String, Object> summary = fineService.finesOfUser(STUDENT_ID);

        assertThat(summary)
                .containsEntry("fine", 320L)
                .containsEntry("unpaidFine", 300L)
                .containsEntry("runningFine", 20L)
                .containsEntry("limit", 500L)
                .containsEntry("canBorrow", true);
        assertThat((List<?>) summary.get("items")).hasSize(2);
    }

    @Test
    void collectAllMarksFinesPaidWithAdminAndTime() {
        IssueRecord a = add(returned(1L, 300, false));
        IssueRecord b = add(returned(2L, 250, false));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(issueRecordRepository.findUnpaidFinesForUpdate(STUDENT_ID)).thenReturn(List.of(a, b));

        Map<String, Object> result = fineService.collectAll(STUDENT_ID);

        assertThat(result).containsEntry("amountCollected", 550L).containsEntry("recordsCleared", 2)
                .containsEntry("collectedBy", "admin@test.local");
        assertThat(List.of(a, b)).allSatisfy(r -> {
            assertThat(r.isPaidFine()).isTrue();
            assertThat(r.getFineCollectedBy()).isEqualTo("admin@test.local");
            assertThat(r.getFinePaidAt()).isNotNull();
        });
        verify(issueRecordRepository).saveAll(List.of(a, b));
        assertThat(fineService.outstandingFine(student)).isZero();
    }

    @Test
    void nothingToCollectWhileBookIsStillOut() {
        add(overdue(1L, 10));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(issueRecordRepository.findUnpaidFinesForUpdate(STUDENT_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> fineService.collectAll(STUDENT_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("still out");
    }

    @Test
    void cannotCollectTheSameFineTwice() {
        IssueRecord paid = add(returned(1L, 300, false));
        paid.setPaidFine(true);
        when(issueRecordRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));

        assertThatThrownBy(() -> fineService.collectOne(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already collected");
        verify(issueRecordRepository, never()).saveAll(any());
    }

    @Test
    void cannotCollectBeforeTheBookIsReturned() {
        IssueRecord out = add(overdue(1L, 10));
        when(issueRecordRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(out));

        assertThatThrownBy(() -> fineService.collectOne(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not returned yet");
    }

    // ---------------------------------------------------------------- helpers

    private IssueRecord add(IssueRecord r) {
        r.setUser(student);
        Book book = new Book();
        book.setTitle("Book " + r.getId());
        r.setBook(book);
        student.getIssueRecords().add(r);
        return r;
    }

    private static IssueRecord returned(Long id, long fine, boolean paid) {
        IssueRecord r = base(id, LocalDate.now().minusDays(30), true);
        r.setReturnDate(LocalDate.now().minusDays(5));
        r.setFine(fine);
        r.setPaidFine(paid);
        return r;
    }

    private static IssueRecord overdue(Long id, int daysLate) {
        return base(id, LocalDate.now().minusDays(daysLate), false);
    }

    private static IssueRecord onTime(Long id) {
        return base(id, LocalDate.now().plusDays(3), false);
    }

    private static IssueRecord base(Long id, LocalDate due, boolean returned) {
        IssueRecord r = new IssueRecord();
        r.setId(id);
        r.setDueDate(due);
        r.setIsReturn(returned);
        return r;
    }
}
