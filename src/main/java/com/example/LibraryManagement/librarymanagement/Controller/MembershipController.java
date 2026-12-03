package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.CollectMembershipRequestDTO;
import com.example.LibraryManagement.librarymanagement.Service.MembershipService;
import com.example.LibraryManagement.librarymanagement.Service.MonthlyDuesReminderService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * Monthly membership fee (paid in cash at the counter) and the monthly dues reminder.
 */
@RestController
@RequestMapping("/api/v1/users")
public class MembershipController {

    private final MembershipService membershipService;
    private final MonthlyDuesReminderService reminderService;

    public MembershipController(MembershipService membershipService, MonthlyDuesReminderService reminderService) {
        this.membershipService = membershipService;
        this.reminderService = reminderService;
    }

    // ---------------- STUDENT ----------------

    @GetMapping("/me/membership")
    public ResponseEntity<Map<String, Object>> myMembership() {
        return ResponseEntity.ok(membershipService.myMembership());
    }

    // ---------------- ADMIN ----------------

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}/membership")
    public ResponseEntity<Map<String, Object>> membershipOfUser(@PathVariable UUID id) {
        return ResponseEntity.ok(membershipService.membershipOfUser(id));
    }

    // body optional: {"months": 3}. Without it, every month that is due now is collected.
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/membership/collect")
    public ResponseEntity<Map<String, Object>> collect(@PathVariable UUID id,
                                                       @RequestBody(required = false) CollectMembershipRequestDTO request) {
        return ResponseEntity.ok(membershipService.collect(id, request == null ? null : request.getMonths()));
    }

    // Sends the monthly dues email + SMS + notification right now (it also runs by itself on the 1st).
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/payment-reminders")
    public ResponseEntity<Map<String, Object>> sendPaymentReminders() {
        return ResponseEntity.ok(reminderService.remindAll());
    }
}
