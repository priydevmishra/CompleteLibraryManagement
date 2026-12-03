package com.example.LibraryManagement.librarymanagement.exception;

// 503: an outside service (SMS, email...) could not be reached; the client may try again later
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}
