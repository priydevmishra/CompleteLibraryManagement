package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.CollectMembershipRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.JoinedOnRequestDTO;
import com.example.LibraryManagement.librarymanagement.Service.MembershipService;
import com.example.LibraryManagement.librarymanagement.Service.MonthlyDuesReminderService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * Monthly membership fee (paid in cash at the counter, counted from each student's joining date)
 * and the dues reminders.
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

    // Admin dashboard: every student whose fee is unpaid today, longest-waiting first.
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/membership/pending")
    public ResponseEntity<Map<String, Object>> pendingFees() {
        return ResponseEntity.ok(membershipService.pendingFees());
    }

    // {"joinedOn": "2026-07-17"}: corrects the day the student's fee cycle starts. Only before any fee was collected.
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/membership/joined-on")
    public ResponseEntity<Map<String, Object>> changeJoinedOn(@PathVariable UUID id,
                                                              @RequestBody(required = false) JoinedOnRequestDTO request) {
        return ResponseEntity.ok(membershipService.changeJoinedOn(id, request == null ? null : request.getJoinedOn()));
    }

    // body optional: {"months": 3}. Without it, every period that is due now is collected.
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/membership/collect")
    public ResponseEntity<Map<String, Object>> collect(@PathVariable UUID id,
                                                       @RequestBody(required = false) CollectMembershipRequestDTO request) {
        return ResponseEntity.ok(membershipService.collect(id, request == null ? null : request.getMonths()));
    }

    // Sends the dues email + SMS + notification to everyone who owes, right now
    // (the daily run reminds each student on their due day and every 3rd day after it).
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/payment-reminders")
    public ResponseEntity<Map<String, Object>> sendPaymentReminders() {
        return ResponseEntity.ok(reminderService.remindAll());
    }
}
