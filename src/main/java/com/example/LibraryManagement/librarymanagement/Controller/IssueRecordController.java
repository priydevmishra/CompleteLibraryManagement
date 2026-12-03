package com.example.LibraryManagement.librarymanagement.Controller;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.IssueStatus;
import com.example.LibraryManagement.librarymanagement.DTO.MessageResponse;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.IssueBookRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.IssueRecordResponseDTO;
import com.example.LibraryManagement.librarymanagement.Service.FineService;
import com.example.LibraryManagement.librarymanagement.Service.IssueRecordService;
import com.example.LibraryManagement.librarymanagement.Service.NotificationService;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * An "issue" = one book lent to one user.
 *   status filter: all | active (still out) | overdue (still out, past due date) | returned
 */
@RestController
@RequestMapping("/api/v1/issues")
public class IssueRecordController {

    @Autowired
    private IssueRecordService service;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private FineService fineService;

    // ---------------- ANY LOGGED-IN USER ----------------

    // borrow a book. body: { "bookId": 12 }
    @PostMapping
    public ResponseEntity<MessageResponse> issueBook(@RequestBody IssueBookRequestDTO request) {
        if (request == null || request.getBookId() == null) {
            throw new BadRequestException("bookId is required");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.issueTheBook(request.getBookId()));
    }

    // borrower or admin only (checked in the service)
    @PostMapping("/{id}/return")
    public ResponseEntity<Map<String, Object>> returnBook(@PathVariable Long id) {
        return ResponseEntity.ok(service.returnTheBook(id));
    }

    // my own issues:  GET /api/v1/issues/me?status=active&q=harry
    @GetMapping("/me")
    public ResponseEntity<Page<IssueRecordResponseDTO>> myIssues(
            @RequestParam(defaultValue = "all") String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(service.myIssues(IssueStatus.from(status), q, Paging.of(page, size, sortBy, sortDir)));
    }

    // ---------------- ADMIN ONLY ----------------

    // all issues, every filter optional:  GET /api/v1/issues?status=overdue&userId=4&bookId=9&q=harry
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<Page<IssueRecordResponseDTO>> searchIssues(
            @RequestParam(defaultValue = "all") String status,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) Long bookId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(service.searchIssues(IssueStatus.from(status), userId, bookId, q,
                Paging.of(page, size, sortBy, sortDir)));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<IssueRecordResponseDTO> getById(@PathVariable Long id) {
        return ResponseEntity.ok(service.getIssueRecordById(id));
    }

    // admin took the cash for the fine of this (returned) issue -> mark it paid
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/fine/collect")
    public ResponseEntity<Map<String, Object>> collectFine(@PathVariable Long id) {
        return ResponseEntity.ok(fineService.collectOne(id));
    }

    // remind one borrower now
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/reminder")
    public ResponseEntity<Map<String, Object>> sendReminder(@PathVariable Long id) {
        notificationService.createReturnReminder(notificationService.getIssueRecord(id));
        return ResponseEntity.ok(Map.of("success", true, "message", "Reminder sent"));
    }

    // run the daily "due tomorrow" reminder job now
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/reminders")
    public ResponseEntity<Map<String, Object>> sendDueReminders() {
        notificationService.sendBulkReminders();
        return ResponseEntity.ok(Map.of("success", true, "message", "Reminders sent for books due tomorrow"));
    }
}
