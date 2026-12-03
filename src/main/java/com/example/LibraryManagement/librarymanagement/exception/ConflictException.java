package com.example.LibraryManagement.librarymanagement.exception;

// 409 - the request is valid but clashes with the current state
// (already registered, book not available, already returned, can't delete because data depends on it...)
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
