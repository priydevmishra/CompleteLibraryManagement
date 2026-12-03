package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.LoginRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.RegisterRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.LoginResponseDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthenticationServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private StorageService storageService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JWTService jwtService;

    @InjectMocks private AuthenticationService authenticationService;

    @Test
    void weakAdminPasswordIsRejectedBeforeAnythingIsSaved() {
        assertThatThrownBy(() -> authenticationService.registerAdminUser(admin("12345678"), null))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(userRepository, storageService, passwordEncoder);
    }

    @Test
    void adminCreatedByAnotherAdminMustChangePassword() {
        when(userRepository.getUserByEmail("new.admin@test.local")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        authenticationService.registerAdminUser(admin("Desk#Keeper42"), null);

        verify(userRepository).save(argThat(u -> u.isMustChangePassword() && u.getRoles().contains("ROLE_ADMIN")));
    }

    @Test
    void loginTellsTheFrontendToShowThePasswordPopup() {
        User student = new User();
        student.setEmail("student@test.local");
        student.setRoles(Set.of("ROLE_USER"));
        student.setMustChangePassword(true);
        when(userRepository.getUserByEmail("student@test.local")).thenReturn(Optional.of(student));
        when(jwtService.generateToken("student@test.local")).thenReturn("jwt");

        LoginRequestDTO login = LoginRequestDTO.builder().email("student@test.local").password("Temp#Pass9").build();
        LoginResponseDTO response = authenticationService.login(login);

        assertThat(response.isMustChangePassword()).isTrue();
        assertThat(response.getJwtToken()).isEqualTo("jwt");
    }

    @Test
    void studentCanLogInWithTheirMobileNumberInAnyCommonFormat() {
        User student = student();
        when(userRepository.findByMobileNumber("+919876543210")).thenReturn(Optional.of(student));
        when(userRepository.getUserByEmail("student@test.local")).thenReturn(Optional.of(student));
        when(jwtService.generateToken("student@test.local")).thenReturn("jwt");

        for (String typed : new String[]{"9876543210", " 098765 43210 ", "+91 98765-43210"}) {
            LoginResponseDTO response = authenticationService.login(
                    LoginRequestDTO.builder().login(typed).password("Temp#Pass9").build());
            assertThat(response.getEmail()).isEqualTo("student@test.local");
        }
        // Spring Security always checks the password against the account's email (the JWT subject).
        verify(authenticationManager, times(3)).authenticate(argThat(token ->
                "student@test.local".equals(token.getPrincipal()) && "Temp#Pass9".equals(token.getCredentials())));
    }

    @Test
    void loginFieldAlsoTakesAnEmailIgnoringCase() {
        User student = student();
        when(userRepository.findByEmailIgnoreCase("Student@Test.local")).thenReturn(Optional.of(student));
        when(userRepository.getUserByEmail("student@test.local")).thenReturn(Optional.of(student));
        when(jwtService.generateToken("student@test.local")).thenReturn("jwt");

        LoginResponseDTO response = authenticationService.login(
                LoginRequestDTO.builder().login("Student@Test.local").password("Temp#Pass9").build());

        assertThat(response.getJwtToken()).isEqualTo("jwt");
    }

    @Test
    void unknownMobileOrGarbageFailsLikeAWrongPassword() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        for (String typed : new String[]{"9123456789", "12345", "not a number"}) {
            assertThatThrownBy(() -> authenticationService.login(
                    LoginRequestDTO.builder().login(typed).password("whatever").build()))
                    .isInstanceOf(BadCredentialsException.class);
        }
        // Unknown ids still go through Spring Security, so they cost the same time as a real account.
        verify(authenticationManager, times(3)).authenticate(any(UsernamePasswordAuthenticationToken.class));
        verify(jwtService, never()).generateToken(any());
    }

    private static User student() {
        User student = new User();
        student.setEmail("student@test.local");
        student.setMobileNumber("+919876543210");
        student.setRoles(Set.of("ROLE_USER"));
        return student;
    }

    private static RegisterRequestDTO admin(String password) {
        RegisterRequestDTO dto = new RegisterRequestDTO();
        dto.setName("New Admin");
        dto.setEmail("new.admin@test.local");
        dto.setPassword(password);
        return dto;
    }
}
