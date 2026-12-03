package com.example.LibraryManagement.librarymanagement.Controller;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.ChangePasswordRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.UserDTO;
import com.example.LibraryManagement.librarymanagement.Service.FineService;
import com.example.LibraryManagement.librarymanagement.Service.UserService;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * /api/v1/users/me/...  -> the logged-in user's own account
 * /api/v1/users/...     -> admin user management
 *
 * The user's own issued books / history: GET /api/v1/issues/me?status=active|returned|all
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    @Autowired
    private UserService userService;

    @Autowired
    private FineService fineService;

    @Autowired
    private ObjectMapper objectMapper;

    // ----------- Logged-in user (own account) -----------

    @GetMapping("/me")
    public ResponseEntity<UserDTO> viewProfile() {
        return ResponseEntity.ok(userService.viewProfile());
    }

    // multipart: part "data" = JSON { name, mobileNumber }, part "avatar" = image (optional)
    @PutMapping(value = "/me", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UserDTO> updateProfile(
            @RequestPart("data") String data,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar) throws JsonProcessingException {
        UserDTO user = objectMapper.readValue(data, UserDTO.class);
        return ResponseEntity.ok(userService.updateProfile(user, avatar));
    }

    // body: { "oldPassword": "...", "newPassword": "..." }
    @PutMapping("/me/password")
    public ResponseEntity<Map<String, Object>> changePassword(@RequestBody ChangePasswordRequestDTO request) {
        userService.changePassword(request);
        return ResponseEntity.ok(Map.of("success", true, "message", "Password changed successfully"));
    }

    @GetMapping("/me/dashboard")
    public ResponseEntity<Map<String, Object>> userDashboard() {
        return ResponseEntity.ok(userService.userDashboard());
    }

    // my fines: { fine (total), unpaidFine, runningFine, limit, canBorrow, items[] }
    @GetMapping("/me/fine")
    public ResponseEntity<Map<String, Object>> getMyFine() {
        return ResponseEntity.ok(fineService.myFines());
    }

    // ----------- Admin only -----------

    // list + search:  GET /api/v1/users?q=priya&page=0&size=10
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<Page<UserDTO>> getAllUsers(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        return ResponseEntity.ok(userService.getAllUsers(q, Paging.of(page, size, sortBy, sortDir)));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<UserDTO> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.getUserById(id));
    }

    // what this user owes (shown at the counter before taking cash)
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}/fines")
    public ResponseEntity<Map<String, Object>> getUserFines(@PathVariable UUID id) {
        return ResponseEntity.ok(fineService.finesOfUser(id));
    }

    // admin took the cash for ALL unpaid fines of this user -> mark them paid
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/fines/collect")
    public ResponseEntity<Map<String, Object>> collectUserFines(@PathVariable UUID id) {
        return ResponseEntity.ok(fineService.collectAll(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteUser(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.deleteUser(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/block")
    public ResponseEntity<Map<String, Object>> blockUser(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.blockUser(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/unblock")
    public ResponseEntity<Map<String, Object>> unblockUser(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.unblockUser(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping(value = "/{id}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> updateAvatar(
            @PathVariable UUID id,
            @RequestPart("avatar") MultipartFile avatar) {
        userService.updateAvatar(id, avatar);
        return ResponseEntity.ok(Map.of("success", true, "message", "Avatar updated successfully"));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}/avatar")
    public ResponseEntity<Map<String, Object>> removeAvatar(@PathVariable UUID id) {
        userService.removeUserAvatar(id);
        return ResponseEntity.ok(Map.of("success", true, "message", "Avatar removed successfully"));
    }
}
