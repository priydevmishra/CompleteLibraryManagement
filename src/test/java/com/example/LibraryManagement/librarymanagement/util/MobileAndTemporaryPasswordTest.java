package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

class MobileAndTemporaryPasswordTest {

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "09876543210", "919876543210", "+919876543210", "+91 98765-43210", "(987) 654 3210"})
    void allCommonFormatsBecomeTheSameNumber(String input) {
        assertThat(MobileNumber.normalize(input)).isEqualTo("+919876543210");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345", "5876543210", "98765432101", "+1 2025550123", "98765abcde"})
    void invalidNumbersAreRejected(String input) {
        assertThatThrownBy(() -> MobileNumber.normalize(input)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void maskHidesTheMiddle() {
        assertThat(MobileNumber.mask("+919876543210")).isEqualTo("+91******3210");
    }

    @RepeatedTest(50)
    void temporaryPasswordAlwaysPassesThePolicy() {
        String password = TemporaryPassword.generate("asha.verma@college.edu");
        assertThat(PasswordPolicy.problems(password, "asha.verma@college.edu")).isEmpty();
        assertThat(password).hasSize(10).doesNotContainAnyWhitespaces().doesNotContain("0", "O", "1", "l", "I");
    }
}
