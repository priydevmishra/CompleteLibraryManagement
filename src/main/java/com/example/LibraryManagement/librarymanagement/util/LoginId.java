package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;

import java.util.Optional;

/**
 * What a user types in the "Email or mobile number" box at login and forgot-password.
 *
 * - contains "@"  -> an email, matched ignoring case
 * - anything else -> an Indian mobile number in any common format ("98765 43210", "+919876543210",
 *                    "09876543210"), normalised the same way it was stored at registration
 *
 * Something that is neither simply finds nobody, so callers answer it exactly like a wrong password.
 */
public final class LoginId {

    private LoginId() {
    }

    public static Optional<User> find(UserRepository users, String login) {
        if (login == null || login.isBlank()) {
            return Optional.empty();
        }
        String id = login.trim();
        if (id.contains("@")) {
            return users.findByEmailIgnoreCase(id);
        }
        try {
            return users.findByMobileNumber(MobileNumber.normalize(id));
        } catch (BadRequestException notAMobileNumber) {
            return Optional.empty();
        }
    }
}
