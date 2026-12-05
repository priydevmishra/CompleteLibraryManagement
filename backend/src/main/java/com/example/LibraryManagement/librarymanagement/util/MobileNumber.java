package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;

import java.util.regex.Pattern;

/**
 * Indian mobile numbers. Accepts "9876543210", "09876543210", "919876543210", "+91 98765-43210"
 * and always stores "+919876543210" (the E.164 form SMS providers need), so the UNIQUE check
 * can't be fooled by spaces or a missing +91.
 */
public final class MobileNumber {

    private static final Pattern TEN_DIGITS = Pattern.compile("[6-9]\\d{9}");

    private MobileNumber() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("Mobile number is required");
        }
        String digits = raw.replaceAll("[\\s\\-()]", "");
        if (digits.startsWith("+91")) {
            digits = digits.substring(3);
        } else if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!TEN_DIGITS.matcher(digits).matches()) {
            throw new BadRequestException("Enter a valid 10-digit Indian mobile number");
        }
        return "+91" + digits;
    }

    /** "+919876543210" -> "+91******3210" (safe to show or log). */
    public static String mask(String mobile) {
        if (mobile == null || mobile.length() < 7) {
            return "****";
        }
        return mobile.substring(0, 3) + "*".repeat(mobile.length() - 7) + mobile.substring(mobile.length() - 4);
    }
}
