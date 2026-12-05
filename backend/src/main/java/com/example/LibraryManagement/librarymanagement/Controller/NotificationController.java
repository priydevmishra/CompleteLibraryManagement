package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.NotificationDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.SendNotificationRequestDTO;
import com.example.LibraryManagement.librarymanagement.Service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// Return reminders live with the issues: POST /api/v1/issues/{id}/reminder and /api/v1/issues/reminders
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    @Autowired
    private NotificationService notificationService;

    // ---------------- Logged-in user (own notifications) ----------------

    @GetMapping
    public ResponseEntity<List<NotificationDTO>> getMyNotifications() {
        return ResponseEntity.ok(notificationService.getNotifications());
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Object>> unreadCount() {
        return ResponseEntity.ok(Map.of("count", notificationService.getUnreadNotificationCount()));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<Map<String, Object>> markRead(@PathVariable Long id) {
        return ResponseEntity.ok(notificationService.tickNotificationRead(id));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Map<String, Object>> markAllRead() {
        return ResponseEntity.ok(notificationService.tickAllNotificationRead());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteNotification(@PathVariable Long id) {
        return ResponseEntity.ok(notificationService.deleteNotification(id));
    }

    @DeleteMapping
    public ResponseEntity<Map<String, Object>> deleteAllNotifications() {
        return ResponseEntity.ok(notificationService.deleteAllNotifications());
    }

    // ---------------- Admin ----------------

    // send a custom notification to one user. body: { email, title, message, type }
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    public ResponseEntity<Map<String, Object>> send(@RequestBody SendNotificationRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(notificationService.send(
                request.getEmail(), request.getMessage(), request.getType(), request.getTitle()));
    }
}
