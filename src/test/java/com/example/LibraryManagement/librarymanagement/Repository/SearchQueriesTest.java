package com.example.LibraryManagement.librarymanagement.Repository;

import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.Category;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real JPQL of BookRepository.search / IssueRecordRepository.search
 * against an in-memory H2 database (no MySQL needed).
 */
@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
class SearchQueriesTest {

    @Autowired private TestEntityManager em;
    @Autowired private BookRepository bookRepository;
    @Autowired private IssueRecordRepository issueRecordRepository;
    @Autowired private UserRepository userRepository;

    private final Pageable byTitle = PageRequest.of(0, 20, Sort.by("title"));
    private final Pageable byId = PageRequest.of(0, 20, Sort.by("id"));

    private Category fantasy, science;
    private Book potter, hobbit, cosmos;
    private User alice, bob;
    private IssueRecord aliceOverdue, aliceActive, aliceReturned, bobActive;

    @BeforeEach
    void setUp() {
        fantasy = em.persist(category("Fantasy"));
        science = em.persist(category("Science"));

        potter = em.persist(book("Harry Potter", "J.K. Rowling", fantasy, true));
        hobbit = em.persist(book("The Hobbit", "J.R.R. Tolkien", fantasy, false));
        cosmos = em.persist(book("Cosmos", "Carl Sagan", science, true));

        alice = em.persist(user("alice@test.local"));
        bob = em.persist(user("bob@test.local"));

        LocalDate today = LocalDate.now();
        aliceOverdue = em.persist(issue(alice, potter, today.minusDays(3), false));
        aliceActive = em.persist(issue(alice, cosmos, today.plusDays(5), false));
        aliceReturned = em.persist(issue(alice, hobbit, today.minusDays(20), true));
        bobActive = em.persist(issue(bob, potter, today.plusDays(10), false));
        em.flush();
    }

    // ---------------------------------------------------------------- books

    @Test
    void noFiltersReturnsAllBooks() {
        assertThat(bookRepository.search(null, null, null, null, byTitle))
                .extracting(Book::getTitle)
                .containsExactly("Cosmos", "Harry Potter", "The Hobbit");
    }

    @Test
    void qMatchesTitleOrAuthorIgnoringCase() {
        assertThat(bookRepository.search("hobBIT", null, null, null, byTitle))
                .extracting(Book::getTitle).containsExactly("The Hobbit");
        assertThat(bookRepository.search("sagan", null, null, null, byTitle))
                .extracting(Book::getTitle).containsExactly("Cosmos");
    }

    @Test
    void filtersCombine() {
        assertThat(bookRepository.search(null, fantasy.getId(), null, true, byTitle))
                .extracting(Book::getTitle).containsExactly("Harry Potter");
        assertThat(bookRepository.search(null, null, "j.r.r. tolkien", null, byTitle))
                .extracting(Book::getTitle).containsExactly("The Hobbit");
        assertThat(bookRepository.search("potter", science.getId(), null, null, byTitle)).isEmpty();
    }

    // ---------------------------------------------------------------- issues

    @Test
    void userSeesOnlyOwnRecords() {
        assertThat(issueRecordRepository.search("alice@test.local", null, null, null, null, null, byId))
                .containsExactly(aliceOverdue, aliceActive, aliceReturned);
    }

    @Test
    void activeMeansNotReturned() {
        assertThat(issueRecordRepository.search(null, null, null, null, false, null, byId))
                .containsExactly(aliceOverdue, aliceActive, bobActive);
    }

    @Test
    void overdueMeansNotReturnedAndPastDueDate() {
        assertThat(issueRecordRepository.search(null, null, null, null, false, LocalDate.now(), byId))
                .containsExactly(aliceOverdue);
    }

    @Test
    void returnedOnly() {
        assertThat(issueRecordRepository.search(null, null, null, null, true, null, byId))
                .containsExactly(aliceReturned);
    }

    @Test
    void filterByUserIdBookIdAndTitle() {
        assertThat(issueRecordRepository.search(null, bob.getId(), null, null, null, null, byId))
                .containsExactly(bobActive);
        assertThat(issueRecordRepository.search(null, null, potter.getId(), null, null, null, byId))
                .containsExactly(aliceOverdue, bobActive);
        assertThat(issueRecordRepository.search(null, null, null, "COSMOS", null, null, byId))
                .containsExactly(aliceActive);
    }

    // ---------------------------------------------------------------- borrowing rules / fines

    @Test
    void userAlreadyHoldingABookIsDetected() {
        assertThat(issueRecordRepository.existsByUser_IdAndBook_IdAndIsReturnFalse(alice.getId(), potter.getId())).isTrue();
        // returned copy does not count
        assertThat(issueRecordRepository.existsByUser_IdAndBook_IdAndIsReturnFalse(alice.getId(), hobbit.getId())).isFalse();
        assertThat(issueRecordRepository.existsByUser_IdAndBook_IdAndIsReturnFalse(bob.getId(), cosmos.getId())).isFalse();
    }

    @Test
    void onlyReturnedUnpaidFinesAreCollectable() {
        aliceReturned.setFine(150);
        IssueRecord paidOne = issue(alice, cosmos, LocalDate.now().minusDays(40), true);
        paidOne.setFine(90);
        paidOne.setPaidFine(true);
        em.persist(paidOne);
        aliceOverdue.setFine(999);          // not returned yet -> not collectable
        em.flush();

        assertThat(issueRecordRepository.findUnpaidFinesForUpdate(alice.getId())).containsExactly(aliceReturned);
        assertThat(issueRecordRepository.findUnpaidFinesForUpdate(bob.getId())).isEmpty();
    }

    // ---------------------------------------------------------------- users (UUID id, unique mobile)

    @Test
    void usersGetAUuidAndMobileMustBeUnique() {
        assertThat(alice.getId()).isNotNull().isNotEqualTo(bob.getId());
        assertThat(userRepository.findById(alice.getId())).contains(alice);

        alice.setMobileNumber("+919876543210");
        em.flush();
        assertThat(userRepository.existsByMobileNumber("+919876543210")).isTrue();
        assertThat(userRepository.existsByEmailIgnoreCase("ALICE@test.local")).isTrue();

        User copy = user("carol@test.local");
        copy.setMobileNumber("+919876543210");
        assertThatThrownBy(() -> { em.persist(copy); em.flush(); })
                .isInstanceOf(org.hibernate.exception.ConstraintViolationException.class);
    }

    @Test
    void adminDetection() {
        assertThat(userRepository.anyAdminExists()).isFalse();
        User admin = user("librarian@test.local");
        admin.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
        em.persist(admin);
        em.flush();
        assertThat(userRepository.anyAdminExists()).isTrue();
    }

    // ---------------------------------------------------------------- helpers

    private static Category category(String name) {
        Category c = new Category();
        c.setName(name);
        return c;
    }

    private static Book book(String title, String author, Category category, boolean available) {
        Book b = new Book();
        b.setTitle(title);
        b.setAuthorName(author);
        b.setCategory(category);
        b.setAvailable(available);
        b.setQuantity(available ? 2 : 0);
        return b;
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setName(email);
        u.setPassword("hash");
        u.setRoles(Set.of("ROLE_USER"));
        return u;
    }

    private static IssueRecord issue(User user, Book book, LocalDate dueDate, boolean returned) {
        IssueRecord r = new IssueRecord();
        r.setUser(user);
        r.setBook(book);
        r.setIssueDate(dueDate.minusDays(14));
        r.setDueDate(dueDate);
        r.setIsReturn(returned);
        return r;
    }
}
