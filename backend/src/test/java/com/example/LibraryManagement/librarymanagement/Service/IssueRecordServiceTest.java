package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.IssueStatus;
import com.example.LibraryManagement.librarymanagement.DTO.MessageResponse;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.BookRepository;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IssueRecordServiceTest {

    private static final long FINE_PER_DAY = 5;

    @Mock private IssueRecordRepository issueRecordRepository;
    @Mock private BookRepository bookRepository;
    @Mock private UserRepository userRepository;
    @Mock private SqsClient sqsClient;
    @Spy  private ObjectMapper objectMapper = new ObjectMapper();
    @Spy  private FineService fineService = new FineService(FINE_PER_DAY, 500, null, null);

    @InjectMocks private IssueRecordService service;

    private User student;
    private User otherStudent;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "finePerDay", FINE_PER_DAY);
        ReflectionTestUtils.setField(service, "allowedDays", 14);
        ReflectionTestUtils.setField(service, "issueReturnQueueURL", "https://sqs.test/queue");

        student = user(1L, "student@test.local");
        otherStudent = user(2L, "other@test.local");

        // simulates the transaction that @Transactional opens in the real app
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------
    @Nested
    class Issue {

        @Test
        void issuesBookAndUpdatesStock() {
            Book book = book(10L, 1, true);
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            MessageResponse response = service.issueTheBook(student.getId(), 10L);

            assertThat(response.isSuccess()).isTrue();
            assertThat(book.getQuantity()).isZero();
            assertThat(book.getAvailable()).isFalse();   // last copy taken
            assertThat(book.getBorrowCount()).isEqualTo(1);
            verify(issueRecordRepository).save(argThat(r ->
                    r.getUser() == student && r.getBook() == book && !r.getIsReturn()
                            && r.getDueDate().equals(LocalDate.now().plusDays(14))));
        }

        @Test
        void usesTheRowLockNotAPlainFind() {
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 3, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            service.issueTheBook(student.getId(), 10L);

            verify(bookRepository).findByIdForUpdate(10L);
            verify(bookRepository, never()).findById(any());
        }

        @Test
        void sameBookCannotBeBorrowedTwiceWithoutReturning() {
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 3, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
            when(issueRecordRepository.existsByUser_IdAndBook_IdAndIsReturnFalse(student.getId(), 10L)).thenReturn(true);

            assertThatThrownBy(() -> service.issueTheBook(student.getId(), 10L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Take it back before issuing it again");
            verify(issueRecordRepository, never()).save(any());
        }

        @Test
        void fineAbove500BlocksBorrowing() {
            student.setIssueRecords(Set.of(returnedWithFine(1L, 505, false)));
            Book book = book(10L, 3, true);
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            assertThatThrownBy(() -> service.issueTheBook(student.getId(), 10L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("₹505")
                    .hasMessageContaining("Collect the fine first");
            verify(issueRecordRepository, never()).save(any());
            assertThat(book.getQuantity()).isEqualTo(3);
        }

        @Test
        void growingFineOnOverdueBookAlsoCounts() {
            IssueRecord overdue = new IssueRecord();
            overdue.setId(2L);
            overdue.setIsReturn(false);
            overdue.setDueDate(LocalDate.now().minusDays(101));     // 101 days x ₹5 = ₹505
            student.setIssueRecords(Set.of(overdue));
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 3, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            assertThatThrownBy(() -> service.issueTheBook(student.getId(), 10L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Take back the overdue book");
        }

        @Test
        void fineOfExactly500OrPaidFinesStillAllowBorrowing() {
            student.setIssueRecords(Set.of(returnedWithFine(1L, 500, false), returnedWithFine(2L, 900, true)));
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 3, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            assertThat(service.issueTheBook(student.getId(), 10L).isSuccess()).isTrue();
            verify(issueRecordRepository).save(any());
        }

        @Test
        void unknownStudentIs404() {
            UUID nobody = UUID.randomUUID();
            when(userRepository.findById(nobody)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.issueTheBook(nobody, 10L))
                    .isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(bookRepository);
        }

        @Test
        void blockedStudentCannotBeIssuedABook() {
            student.setLocked(true);
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            assertThatThrownBy(() -> service.issueTheBook(student.getId(), 10L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("blocked");
            verifyNoInteractions(bookRepository);
            verify(issueRecordRepository, never()).save(any());
        }

        @Test
        void booksAreIssuedToStudentsNotToLibrarians() {
            User librarian = user(99L, "admin@test.local");
            librarian.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
            when(userRepository.findById(librarian.getId())).thenReturn(Optional.of(librarian));

            assertThatThrownBy(() -> service.issueTheBook(librarian.getId(), 10L))
                    .isInstanceOf(BadRequestException.class);
            verifyNoInteractions(bookRepository);
        }

        @Test
        void issueDoesNotDependOnWhoIsLoggedIn() {
            // the librarian is logged in; the record still belongs to the chosen student
            loggedInAs(user(99L, "admin@test.local"), "ROLE_ADMIN", "ROLE_USER");
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 2, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            service.issueTheBook(student.getId(), 10L);

            verify(issueRecordRepository).save(argThat(r -> r.getUser() == student));
            verify(userRepository, never()).getUserByEmail(any());
        }

        private IssueRecord returnedWithFine(Long id, long fine, boolean paid) {
            IssueRecord r = new IssueRecord();
            r.setId(id);
            r.setIsReturn(true);
            r.setDueDate(LocalDate.now().minusDays(30));
            r.setFine(fine);
            r.setPaidFine(paid);
            return r;
        }

        @Test
        void outOfStockBookIsRejected() {
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 0, false)));

            assertThatThrownBy(() -> service.issueTheBook(student.getId(), 10L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("No copy of 'Clean Code'");
            verify(issueRecordRepository, never()).save(any());
        }

        @Test
        void emailIsSentOnlyAfterCommit() {
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 2, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            service.issueTheBook(student.getId(), 10L);
            verifyNoInteractions(sqsClient);           // nothing sent while still in the transaction

            commit();
            verify(sqsClient).sendMessage(any(SendMessageRequest.class));
        }

        @Test
        void issueEmailGoesToTheStudentWithALinkToTheirBooks() {
            ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 2, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));

            service.issueTheBook(student.getId(), 10L);
            commit();

            org.mockito.ArgumentCaptor<SendMessageRequest> sent = org.mockito.ArgumentCaptor.forClass(SendMessageRequest.class);
            verify(sqsClient).sendMessage(sent.capture());
            assertThat(sent.getValue().messageBody())
                    .contains("\"email\":\"" + student.getEmail() + "\"")
                    .contains("https://app.test/my-books");
        }

        @Test
        void sqsFailureAfterCommitDoesNotBreakTheRequest() {
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 2, true)));
            when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
            when(sqsClient.sendMessage(any(SendMessageRequest.class))).thenThrow(new RuntimeException("SQS down"));

            service.issueTheBook(student.getId(), 10L);

            assertThatCode(IssueRecordServiceTest.this::commit).doesNotThrowAnyException();
        }
    }

    // ------------------------------------------------------------------
    @Nested
    class Return {

        @Test
        void onTimeReturnHasNoFine() {
            Book book = book(10L, 0, false);
            IssueRecord record = record(50L, student, book, LocalDate.now().plusDays(3));
            stubLookups(record, book);

            Map<String, Object> result = service.returnTheBook(50L);

            assertThat(result).containsEntry("success", true).containsEntry("fine", 0L);
            assertThat(record.getIsReturn()).isTrue();
            assertThat(record.getReturnDate()).isEqualTo(LocalDate.now());
            assertThat(book.getQuantity()).isEqualTo(1);
            assertThat(book.getAvailable()).isTrue();   // back in stock
        }

        @Test
        void lateReturnIsFinedPerDay() {
            Book book = book(10L, 0, false);
            IssueRecord record = record(50L, student, book, LocalDate.now().minusDays(3));
            stubLookups(record, book);

            service.returnTheBook(50L);

            assertThat(record.getLateDays()).isEqualTo(3);
            assertThat(record.getFine()).isEqualTo(3 * FINE_PER_DAY);
        }

        @Test
        void cannotReturnTwice() {
            Book book = book(10L, 0, false);
            IssueRecord record = record(50L, student, book, LocalDate.now().plusDays(3));
            record.setIsReturn(true);
            when(issueRecordRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(record));

            assertThatThrownBy(() -> service.returnTheBook(50L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already returned");
            assertThat(book.getQuantity()).isZero();   // stock not incremented again
        }

        private void stubLookups(IssueRecord record, Book book) {
            when(issueRecordRepository.findByIdForUpdate(record.getId())).thenReturn(Optional.of(record));
            when(bookRepository.findByIdForUpdate(book.getId())).thenReturn(Optional.of(book));
        }
    }

    // ------------------------------------------------------------------
    // ?status=... is turned into the right repository filters (empty page returned, only the arguments matter)
    @Nested
    class StatusFilter {

        private final Pageable pageable = PageRequest.of(0, 10);

        @BeforeEach
        void emptyResult() {
            lenient().when(issueRecordRepository.search(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(Page.empty());
        }

        @Test
        void myActiveIssuesAreOnlyMineAndNotReturned() {
            loggedInAs(student, "ROLE_USER");
            service.myIssues(IssueStatus.ACTIVE, "  ", pageable);
            verify(issueRecordRepository).search("student@test.local", null, null, null, false, null, pageable);
        }

        @Test
        void overdueMeansNotReturnedAndDueBeforeToday() {
            service.searchIssues(IssueStatus.OVERDUE, null, 9L, null, pageable);
            verify(issueRecordRepository).search(null, null, 9L, null, false, LocalDate.now(), pageable);
        }

        @Test
        void returnedMeansReturnedTrue() {
            UUID userId = UUID.randomUUID();
            service.searchIssues(IssueStatus.RETURNED, userId, null, "harry", pageable);
            verify(issueRecordRepository).search(null, userId, null, "harry", true, null, pageable);
        }

        @Test
        void allAppliesNoStatusFilter() {
            service.searchIssues(IssueStatus.ALL, null, null, null, pageable);
            verify(issueRecordRepository).search(null, null, null, null, null, null, pageable);
        }

        @Test
        void statusTextIsCaseInsensitiveAndUnknownIs400() {
            assertThat(IssueStatus.from("Overdue")).isEqualTo(IssueStatus.OVERDUE);
            assertThat(IssueStatus.from(null)).isEqualTo(IssueStatus.ALL);
            assertThatThrownBy(() -> IssueStatus.from("lost"))
                    .isInstanceOf(BadRequestException.class);
        }
    }

    // ------------------------------------------------------------------ helpers

    private void commit() {
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
    }

    private static void loggedInAs(User user, String... roles) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(user.getEmail(), null, roles));
    }

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(new UUID(0, id));
        u.setName("User " + id);
        u.setEmail(email);
        u.setRoles(Set.of("ROLE_USER"));
        return u;
    }

    private static Book book(Long id, int quantity, boolean available) {
        Book b = new Book();
        b.setId(id);
        b.setTitle("Clean Code");
        b.setAuthorName("Robert Martin");
        b.setQuantity(quantity);
        b.setAvailable(available);
        return b;
    }

    private static IssueRecord record(Long id, User user, Book book, LocalDate dueDate) {
        IssueRecord r = new IssueRecord();
        r.setId(id);
        r.setUser(user);
        r.setBook(book);
        r.setIssueDate(dueDate.minusDays(14));
        r.setDueDate(dueDate);
        r.setIsReturn(false);
        return r;
    }
}
