package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.util.AppLink;
import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.IssueStatus;
import com.example.LibraryManagement.librarymanagement.DTO.MessageResponse;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.IssueRecordResponseDTO;
import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.BookRepository;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Slf4j
@Service
public class IssueRecordService {

    @Autowired
    private IssueRecordRepository issueRecordRepository;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SqsClient sqsClient;

    @Autowired
    private FineService fineService;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${aws.sqs.issue-return-notification-queue-url}")
    private String issueReturnQueueURL;

    @Value("${library.late.finePerDay}")
    private long finePerDay;

    @Value("${issueRecord.book.returnedDays}")
    private int allowedDays;

    @Value("${library.name:City Library}")
    private String libraryName;

    /** Web app address for links in emails and SMS (FRONTEND_URL); empty = messages carry no link. */
    @Value("${library.frontend-url:}")
    private String frontendUrl;


    private IssueRecordResponseDTO mapToDto(IssueRecord record) {
        IssueRecordResponseDTO dto = new IssueRecordResponseDTO();

        dto.setIssueRecordId(record.getId());
        dto.setTitle(record.getBook().getTitle());
        dto.setAuthorName(record.getBook().getAuthorName());
        dto.setIsbn(record.getBook().getIsbn());
        dto.setIssueDate(record.getIssueDate());
        dto.setDueDate(record.getDueDate());
        dto.setReturnDate(record.getReturnDate());
        dto.setIsReturn(record.getIsReturn());
        dto.setFine(record.getFine());
        dto.setPaidFine(record.isPaidFine());
        dto.setFinePaidAt(record.getFinePaidAt());
        dto.setStudentName(record.getUser().getName());

        return dto;
    }


    // Issuing/returning changes book quantity & availability, so the book caches are cleared too.
    @Transactional
    @CacheEvict(value = {
            "issueRecordById",
            "bookById", "similarBooks"
    }, allEntries = true)
    public MessageResponse issueTheBook(UUID userId, Long bookId) {

        // Only the librarian calls this (POST /api/v1/issues is admin-only), handing the book over at the counter.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Student", "id", userId.toString()));

        if (user.getRoles() != null && user.getRoles().contains("ROLE_ADMIN")) {
            throw new BadRequestException("Books can only be issued to students.");
        }
        if (user.isLocked()) {
            throw new ConflictException(user.getName() + "'s account is blocked. Unblock it before issuing a book.");
        }

        // row lock: concurrent issues of the same book are processed one after another
        Book book = bookRepository.findByIdForUpdate(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book", "ID", bookId.toString()));

        if (!Boolean.TRUE.equals(book.getAvailable()) || book.getQuantity() <= 0) {
            throw new ConflictException("No copy of '" + book.getTitle() + "' is available right now.");
        }

        // Only one copy of the same book per student. Safe against double-clicks: the book row is locked above.
        if (issueRecordRepository.existsByUser_IdAndBook_IdAndIsReturnFalse(user.getId(), book.getId())) {
            throw new ConflictException(user.getName() + " already has '" + book.getTitle()
                    + "'. Take it back before issuing it again.");
        }

        // Fine above the limit (₹500 by default) -> collect it at the counter first.
        fineService.checkCanBorrow(user);

        IssueRecord record = new IssueRecord();
        record.setBook(book);
        record.setUser(user);
        record.setIssueDate(LocalDate.now());
        record.setDueDate(LocalDate.now().plusDays(allowedDays));
        record.setIsReturn(false);

        book.setQuantity(book.getQuantity() - 1);
        book.setAvailable(book.getQuantity() > 0);
        book.setBorrowCount(book.getBorrowCount() + 1);

        issueRecordRepository.save(record);
        bookRepository.save(book);

        String issueTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));

        String html = """
    <!DOCTYPE html>
    <html lang="en">
    <head>
        <meta charset="UTF-8">
        <title>Book Issue Confirmation</title>
    </head>

    <body style="font-family:Arial, sans-serif; background:#f4f6f8; padding:20px;">

    <div style="max-width:600px; margin:0 auto; background:#ffffff; padding:20px;
                border-radius:10px; box-shadow:0 4px 12px rgba(0,0,0,0.1);">

        <h1 style="color:#0b66d1; font-size:22px; margin:0 0 15px 0;">
            Book Issue Confirmation
        </h1>

        <p>Hello %s,</p>

        <p>Your book has been successfully issued. Below are the details:</p>

        <div style="margin-bottom:10px;">
            <span style="font-weight:bold; color:#374151;">Book Title:</span>
            <span style="color:#111827;">%s</span>
        </div>

        <div style="margin-bottom:10px;">
            <span style="font-weight:bold; color:#374151;">Issued At:</span>
            <span style="color:#111827;">%s</span>
        </div>

        <div style="margin-bottom:10px;">
            <span style="font-weight:bold; color:#374151;">Due Date:</span>
            <span style="color:#111827;">%s</span>
        </div>

        <div style="margin-bottom:10px;">
            <span style="font-weight:bold; color:#374151;">Issue Record ID:</span>
            <span style="color:#111827;">%d</span>
        </div>

        <p>Please ensure the book is returned on or before the due date to avoid late fees.</p>

        %s

        <div style="margin-top:20px; text-align:center; color:#6b7280; font-size:13px;">
            © %d %s — All Rights Reserved
        </div>

    </div>

    </body>
    </html>
    """.formatted(
                user.getName(),
                book.getTitle(),
                issueTime,
                record.getDueDate(),
                record.getId(),
                AppLink.emailButton(frontendUrl, AppLink.MY_BOOKS, "See my books"),
                LocalDate.now().getYear(),
                libraryName
        );

        // Only email the user once the issue is really saved in the database.
        publishAfterCommit(Map.of(
                "eventType", "ISSUE_BOOK",
                "email", user.getEmail(),
                "subject", "Book Issue Confirmation",
                "body", html
        ));

        return new MessageResponse(
                record.getId(),
                "Book issued successfully!",
                HttpStatus.OK.value(),
                LocalDateTime.now(),
                true
        );
    }


    @Transactional
    @CacheEvict(value = {
            "issueRecordById",
            "bookById", "similarBooks"
    }, allEntries = true)
    public Map<String, Object> returnTheBook(Long issueRecordId) {

        IssueRecord record = issueRecordRepository.findByIdForUpdate(issueRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("IssueRecord", "id", issueRecordId.toString()));

        // Only the librarian calls this (admin-only endpoint), once the book is physically back at the counter.
        if (Boolean.TRUE.equals(record.getIsReturn())) {
            throw new ConflictException("Book is already returned");
        }

        Book book = bookRepository.findByIdForUpdate(record.getBook().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Book", "ID", record.getBook().getId().toString()));

        record.setIsReturn(true);
        record.setReturnDate(LocalDate.now());

        long lateDays = 0;
        if (LocalDate.now().isAfter(record.getDueDate())) {
            lateDays = ChronoUnit.DAYS.between(record.getDueDate(), LocalDate.now());
        }

        long fine = lateDays * finePerDay;

        record.setLateDays(lateDays);
        record.setFine(fine);

        book.setQuantity(book.getQuantity() + 1);
        book.setAvailable(book.getQuantity() > 0);

        issueRecordRepository.save(record);
        bookRepository.save(book);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));

        String html = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>Book Return Confirmation</title>
</head>

<body style="font-family:Arial, sans-serif; background:#f4f6f8; padding:20px;">

<div style="max-width:600px; margin:0 auto; background:#ffffff; padding:20px;
            border-radius:10px; box-shadow:0 4px 12px rgba(0,0,0,0.1);">

    <h1 style="color:#0b66d1; font-size:22px; margin:0 0 15px 0;">
        Book Return Confirmation
    </h1>

    <p>Hello %s,</p>

    <p>Your book return has been successfully processed. Below are the details:</p>

    <div style="margin-bottom:10px;">
        <span style="font-weight:bold; color:#374151;">Book Title:</span>
        <span style="color:#111827;">%s</span>
    </div>

    <div style="margin-bottom:10px;">
        <span style="font-weight:bold; color:#374151;">Returned At:</span>
        <span style="color:#111827;">%s</span>
    </div>

    <div style="margin-bottom:10px;">
        <span style="font-weight:bold; color:#374151;">Late Days:</span>
        <span style="color:#111827;">%d</span>
    </div>

    <div style="margin-bottom:10px;">
        <span style="font-weight:bold; color:#374151;">Fine Amount:</span>
        <span style="color:#111827;">₹%d</span>
    </div>

    <div style="margin-bottom:10px;">
        <span style="font-weight:bold; color:#374151;">Issue Record ID:</span>
        <span style="color:#111827;">%d</span>
    </div>

    <p>If anything looks incorrect, please contact the library administration.</p>

    %s

    <div style="margin-top:20px; text-align:center; color:#6b7280; font-size:13px;">
        © %d %s — All Rights Reserved
    </div>

</div>

</body>
</html>
""".formatted(
                record.getUser().getName(),
                record.getBook().getTitle(),
                timestamp,
                lateDays,
                fine,
                record.getId(),
                AppLink.emailButton(frontendUrl, AppLink.MY_BOOKS, "See my books and fines"),
                LocalDate.now().getYear(),
                libraryName
        );

        publishAfterCommit(Map.of(
                "issueRecordId", record.getId(),
                "eventType", "RETURN_BOOK",
                "email", record.getUser().getEmail(),
                "body", html
        ));

        // The return itself succeeded; the email is sent in the background.
        return Map.of(
                "issueRecordId", record.getId(),
                "lateDays", lateDays,
                "fine", fine,
                "html", html,
                "success", true
        );
    }

    /**
     * Sends the event to SQS only after the database transaction commits, so users never get an
     * email for an issue/return that was rolled back. A failed send is logged and never undoes the
     * issue/return itself.
     */
    private void publishAfterCommit(Map<String, Object> message) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    sqsClient.sendMessage(SendMessageRequest.builder()
                            .queueUrl(issueReturnQueueURL)
                            .messageBody(objectMapper.writeValueAsString(message))
                            .build());
                } catch (Exception e) {
                    log.error("Failed to publish {} event to SQS", message.get("eventType"), e);
                }
            }
        });
    }


    /**
     * GET /api/v1/issues/me - the logged-in user's own records.
     * Replaces: /issuerecord/history, /issuerecord/active-user, /users/issued, /users/history
     */
    @Transactional(readOnly = true)
    public Page<IssueRecordResponseDTO> myIssues(IssueStatus status, String q, Pageable pageable) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return search(email, null, null, status, q, pageable);
    }

    /**
     * GET /api/v1/issues - admin view of all records, with optional filters.
     * Replaces: /issuerecord/active, /issuerecord/overdue, /issuerecord/book/{bookId}
     */
    @Transactional(readOnly = true)
    public Page<IssueRecordResponseDTO> searchIssues(IssueStatus status, UUID userId, Long bookId, String q, Pageable pageable) {
        return search(null, userId, bookId, status, q, pageable);
    }

    private Page<IssueRecordResponseDTO> search(String email, UUID userId, Long bookId,
                                                IssueStatus status, String q, Pageable pageable) {
        IssueStatus s = (status == null) ? IssueStatus.ALL : status;

        Boolean returned = switch (s) {
            case ACTIVE, OVERDUE -> false;
            case RETURNED -> true;
            case ALL -> null;
        };
        LocalDate dueBefore = (s == IssueStatus.OVERDUE) ? LocalDate.now() : null;

        return issueRecordRepository
                .search(email, userId, bookId, Paging.blankToNull(q), returned, dueBefore, pageable)
                .map(this::mapToDto);
    }


    @Transactional(readOnly = true)
    @Cacheable(value = "issueRecordById", key = "#id")
    public IssueRecordResponseDTO getIssueRecordById(Long id) {
        IssueRecord record = issueRecordRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IssueRecord", "id", id.toString()));
        return mapToDto(record);
    }
}
