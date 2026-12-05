package com.example.LibraryManagement.librarymanagement.util;

import java.security.SecureRandom;

/**
 * Random first password for accounts created by the librarian. Always passes PasswordPolicy.
 * Leaves out look-alike characters (0/O, 1/l/I) because it is read out or typed from an SMS.
 */
public final class TemporaryPassword {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "@#$%&*!?";
    private static final String ALL = UPPER + LOWER + DIGITS + SPECIAL;
    private static final int LENGTH = 10;

    private TemporaryPassword() {
    }

    public static String generate(String email) {
        while (true) {
            char[] chars = new char[LENGTH];
            chars[0] = pick(UPPER);
            chars[1] = pick(LOWER);
            chars[2] = pick(DIGITS);
            chars[3] = pick(SPECIAL);
            for (int i = 4; i < LENGTH; i++) {
                chars[i] = pick(ALL);
            }
            // shuffle so the character types are not always in the same positions
            for (int i = chars.length - 1; i > 0; i--) {
                int j = RANDOM.nextInt(i + 1);
                char t = chars[i];
                chars[i] = chars[j];
                chars[j] = t;
            }
            String candidate = new String(chars);
            if (PasswordPolicy.problems(candidate, email).isEmpty()) {
                return candidate;
            }
        }
    }

    private static char pick(String from) {
        return from.charAt(RANDOM.nextInt(from.length()));
    }
}
