package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.*;

class PasswordPolicyTest {

    private static final String EMAIL = "priya.sharma@college.edu";

    @Test
    void strongPasswordPasses() {
        assertThatCode(() -> PasswordPolicy.check("Lib#Card2024", EMAIL)).doesNotThrowAnyException();
        assertThat(PasswordPolicy.problems("x9!Kq@Zt", EMAIL)).isEmpty();   // exactly 8 characters
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "Ab1!xyz,               8 to 64 characters",
            "lib#card2024,          uppercase",
            "LIB#CARD2024,          lowercase",
            "Lib#CardBook,          digit",
            "LibCard2024x,          special character",
            "'Lib #Card2024',       spaces",
            "Priya.Sharma#1,        email name",
            "MyPassword#2024,       common words",
            "Qwerty@2024x,          common words",
    })
    void weakPasswordsAreRejectedWithAReason(String password, String expectedReason) {
        assertThatThrownBy(() -> PasswordPolicy.check(password, EMAIL))
                .isInstanceOf(BadRequestException.class)
                .hasMessageStartingWith("Password is too weak")
                .hasMessageContaining(expectedReason);
    }

    @Test
    void allProblemsAreListedTogether() {
        assertThat(PasswordPolicy.problems("abc", EMAIL)).hasSize(4);   // length, uppercase, digit, special
    }

    @Test
    void missingOrTooLongPasswordIsRejected() {
        assertThat(PasswordPolicy.problems(null, EMAIL)).containsExactly("password is required");
        assertThat(PasswordPolicy.problems("Aa1!" + "x".repeat(61), EMAIL)).anyMatch(p -> p.contains("8 to 64"));
    }
}
