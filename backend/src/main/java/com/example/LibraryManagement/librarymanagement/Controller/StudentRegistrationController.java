package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.StudentRegistrationRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.VerifyRegistrationRequestDTO;
import com.example.LibraryManagement.librarymanagement.Service.StudentRegistrationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Librarian (ADMIN) creates a student account at the counter:
 *   1. POST /api/v1/users/registrations                 { name, email, mobileNumber } -> OTP SMS to the student
 *   2. POST /api/v1/users/registrations/{id}/verify     { otp }  -> account created, temporary password returned
 *      POST /api/v1/users/registrations/{id}/resend-otp           (if the SMS did not arrive)
 */
@RestController
@RequestMapping("/api/v1/users/registrations")
@PreAuthorize("hasRole('ADMIN')")
public class StudentRegistrationController {

    @Autowired
    private StudentRegistrationService registrationService;

    @PostMapping
    public ResponseEntity<Map<String, Object>> start(@RequestBody StudentRegistrationRequestDTO request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(registrationService.start(request));
    }

    @PostMapping("/{id}/resend-otp")
    public ResponseEntity<Map<String, Object>> resendOtp(@PathVariable String id) {
        return ResponseEntity.ok(registrationService.resendOtp(id));
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<Map<String, Object>> verify(@PathVariable String id,
                                                      @RequestBody VerifyRegistrationRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(registrationService.verify(id, request == null ? null : request.getOtp()));
    }
}
