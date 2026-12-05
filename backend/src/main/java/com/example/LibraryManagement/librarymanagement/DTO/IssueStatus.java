package com.example.LibraryManagement.librarymanagement.DTO;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;

import java.util.Locale;

/**
 * Filter for issue-record lists:  ?status=active | overdue | returned | all
 *   ACTIVE   - book is still with the user
 *   OVERDUE  - still with the user and past the due date
 *   RETURNED - book has been returned
 *   ALL      - everything
 */
public enum IssueStatus {
    ALL, ACTIVE, OVERDUE, RETURNED;

    // case-insensitive; blank means ALL; anything else -> 400
    public static IssueStatus from(String value) {
        if (value == null || value.isBlank()) {
            return ALL;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid status '" + value + "'. Use one of: all, active, overdue, returned");
        }
    }
}
