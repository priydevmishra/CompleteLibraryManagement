package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Strong-password rules, used for registration, admin creation and password change.
 *
 *  - 8 to 64 characters, no spaces
 *  - at least one uppercase letter, one lowercase letter, one digit and one special character
 *  - must not contain the part of the email before '@'
 *  - must not contain a very common password such as "password", "qwerty" or "123456"
 *
 * Every broken rule is reported in one message, so the user can fix them all at once.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;
    private static final int BCRYPT_MAX_BYTES = 72;   // BCrypt ignores/refuses anything longer

    private static final List<String> COMMON = List.of(
            "password", "passw0rd", "qwerty", "123456", "111111", "abc123",
            "letmein", "welcome", "iloveyou", "admin", "library");

    private PasswordPolicy() {
    }

    /** Throws 400 with every rule that the password breaks. */
    public static void check(String password, String email) {
        List<String> problems = problems(password, email);
        if (!problems.isEmpty()) {
            throw new BadRequestException("Password is too weak: " + String.join("; ", problems) + ".");
        }
    }

    public static List<String> problems(String password, String email) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            problems.add("password is required");
            return problems;
        }

        if (password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            problems.add("use " + MIN_LENGTH + " to " + MAX_LENGTH + " characters");
        } else if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            problems.add("password is too long");
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            problems.add("do not use spaces");
        }
        if (password.chars().noneMatch(Character::isUpperCase)) {
            problems.add("add an uppercase letter");
        }
        if (password.chars().noneMatch(Character::isLowerCase)) {
            problems.add("add a lowercase letter");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            problems.add("add a digit");
        }
        if (password.chars().allMatch(c -> Character.isLetterOrDigit(c) || Character.isWhitespace(c))) {
            problems.add("add a special character such as ! @ # $ %");
        }

        String lower = password.toLowerCase(Locale.ROOT);
        if (email != null && email.contains("@")) {
            String name = email.substring(0, email.indexOf('@')).toLowerCase(Locale.ROOT);
            if (name.length() >= 3 && lower.contains(name)) {
                problems.add("do not use your email name in the password");
            }
        }
        if (COMMON.stream().anyMatch(lower::contains)) {
            problems.add("avoid common words like 'password', 'qwerty', 'admin' or '123456'");
        }
        return problems;
    }
}
