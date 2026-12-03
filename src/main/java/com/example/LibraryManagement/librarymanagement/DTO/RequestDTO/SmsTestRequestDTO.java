package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

// body of POST /api/sms/test
public record SmsTestRequestDTO(String phoneNumber, String message) {
}
