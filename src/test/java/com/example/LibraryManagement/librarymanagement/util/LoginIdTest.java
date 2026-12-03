package com.example.LibraryManagement.librarymanagement.util;

import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class LoginIdTest {

    private final UserRepository users = mock(UserRepository.class);
    private final User asha = new User();

    @Test
    void anythingWithAnAtSignIsAnEmail() {
        when(users.findByEmailIgnoreCase("asha@test.local")).thenReturn(Optional.of(asha));

        assertThat(LoginId.find(users, "  asha@test.local ")).contains(asha);
        verify(users, never()).findByMobileNumber(any());
    }

    @Test
    void otherwiseItIsAMobileNumberStoredAsPlus91() {
        when(users.findByMobileNumber("+919876543210")).thenReturn(Optional.of(asha));

        assertThat(LoginId.find(users, "98765 43210")).contains(asha);
        assertThat(LoginId.find(users, "09876543210")).contains(asha);
        assertThat(LoginId.find(users, "+91-98765-43210")).contains(asha);
    }

    @Test
    void blankOrNonsenseFindsNobodyWithoutThrowing() {
        assertThat(LoginId.find(users, null)).isEmpty();
        assertThat(LoginId.find(users, "   ")).isEmpty();
        assertThat(LoginId.find(users, "12345")).isEmpty();
        assertThat(LoginId.find(users, "abc")).isEmpty();
        verifyNoInteractions(users);
    }
}
