package com.example.LibraryManagement.librarymanagement.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Builds a safe Pageable from the standard list query params used by every endpoint:
 *   ?page=0&size=10&sortBy=id&sortDir=asc
 *
 * - page below 0 becomes 0
 * - size is kept between 1 and MAX_SIZE (so nobody can ask for a million rows at once)
 * - sortDir is "asc" or "desc" (anything else = asc)
 * An unknown sortBy field is answered with 400 by the GlobalExceptionHandler.
 */
public final class Paging {

    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_SIZE = 100;

    private Paging() {
    }

    public static Pageable of(int page, int size, String sortBy, String sortDir) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        String field = (sortBy == null || sortBy.isBlank()) ? "id" : sortBy;
        Sort sort = "desc".equalsIgnoreCase(sortDir) ? Sort.by(field).descending() : Sort.by(field).ascending();
        return PageRequest.of(safePage, safeSize, sort);
    }

    // For lists whose order is fixed by meaning (e.g. trending = most borrowed first).
    public static Pageable of(int page, int size, Sort fixedSort) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_SIZE), fixedSort);
    }

    /** Blank strings from query params mean "no filter". */
    public static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
