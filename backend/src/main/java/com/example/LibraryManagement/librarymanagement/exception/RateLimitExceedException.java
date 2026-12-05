package com.example.LibraryManagement.librarymanagement.exception;

// 429 - too many requests (OTP cooldown, daily OTP limit, too many wrong attempts)
public class RateLimitExceedException extends RuntimeException {
    public RateLimitExceedException(String message) {
        super(message);
    }
}
