package com.example.LibraryManagement.librarymanagement.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** 6-digit one-time codes, shared by student registration and password reset. */
public final class OtpCode {

    private static final SecureRandom RANDOM = new SecureRandom();

    private OtpCode() {
    }

    public static String generate() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    /** Constant-time compare, so the time taken does not reveal how many digits were right. */
    public static boolean matches(String expected, String given) {
        if (expected == null || given == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                given.trim().getBytes(StandardCharsets.UTF_8));
    }
}
