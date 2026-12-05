package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.SmsTestRequestDTO;
import com.example.LibraryManagement.librarymanagement.Service.SmsService;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manual check that SMSGate works:
 *   POST /api/sms/test   { "phoneNumber": "9876543210", "message": "Hello from the library" }
 *
 * ADMIN only: every call sends a real SMS from the gateway phone's SIM (costs money, could be abused).
 */
@RestController
@RequestMapping("/api/sms")
@PreAuthorize("hasRole('ADMIN')")
public class SmsController {

    private static final int MAX_LENGTH = 480;   // about 3 SMS parts

    @Autowired
    private SmsService smsService;

    @PostMapping("/test")
    public ResponseEntity<Map<String, Object>> sendTestSms(@RequestBody SmsTestRequestDTO request) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            throw new BadRequestException("message is required");
        }
        if (request.message().length() > MAX_LENGTH) {
            throw new BadRequestException("message must be at most " + MAX_LENGTH + " characters");
        }
        String to = SmsService.formatPhoneNumber(request.phoneNumber());   // invalid -> 400

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phoneNumber", MobileNumber.mask(to));
        return smsService.sendSms(to, request.message())
                .map(response -> {
                    body.put("success", true);
                    body.put("message", "SMSGate accepted the SMS. The phone sends it in a moment.");
                    body.put("id", response.id());
                    body.put("state", response.state());
                    return ResponseEntity.ok(body);
                })
                .orElseGet(() -> {
                    body.put("success", false);
                    body.put("message", "SMSGate did not accept the SMS. Check the server log (credentials, phone online?).");
                    return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(body);
                });
    }
}
