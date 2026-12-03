package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.ForgotPasswordRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.LoginRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.ResetPasswordRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.LoginResponseDTO;
import com.example.LibraryManagement.librarymanagement.Service.AuthenticationService;
import com.example.LibraryManagement.librarymanagement.Service.JWTService;
import com.example.LibraryManagement.librarymanagement.Service.PasswordResetService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private JWTService jwtService;

    @Autowired
    private PasswordResetService passwordResetService;

    // There is no public sign-up: the librarian creates student accounts
    // (POST /api/v1/users/registrations) and admins (POST /api/v1/admins).

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(@RequestBody LoginRequestDTO loginRequestDTO){
        return ResponseEntity.ok(authenticationService.login(loginRequestDTO));
    }

    // Revokes the current token (stored in Redis until it would have expired).
    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "Missing Bearer token"));
        }

        jwtService.blacklistToken(authHeader.substring(7));
        // Same answer whether or not the token was still valid: either way it can no longer be used.
        return ResponseEntity.ok(Map.of("success", true, "message", "Logged out successfully"));
    }

    // Forgot password, step 1: OTP by SMS to the account's verified mobile (same answer for unknown emails).
    @PostMapping("/password/forgot")
    public ResponseEntity<Map<String, Object>> forgotPassword(@RequestBody(required = false) ForgotPasswordRequestDTO request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(passwordResetService.requestReset(request == null ? null : request.getEmail()));
    }

    // Forgot password, step 2: right OTP + strong new password.
    @PostMapping("/password/reset")
    public ResponseEntity<Map<String, Object>> resetPassword(@RequestBody(required = false) ResetPasswordRequestDTO request) {
        if (request == null) {
            return ResponseEntity.ok(passwordResetService.resetPassword(null, null, null));
        }
        return ResponseEntity.ok(passwordResetService.resetPassword(
                request.getEmail(), request.getOtp(), request.getNewPassword()));
    }
}
