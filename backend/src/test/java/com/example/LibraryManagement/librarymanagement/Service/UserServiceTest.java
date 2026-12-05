package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.ChangePasswordRequestDTO;
import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import org.mockito.Spy;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final String EMAIL = "student@test.local";

    @Mock private UserRepository userRepository;
    @Mock private IssueRecordRepository issueRecordRepository;
    @Mock private StorageService storageService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private org.modelmapper.ModelMapper modelMapper;
    @Spy  private FineService fineService = new FineService(5, 500, null, null);

    @InjectMocks private UserService userService;

    private User user;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(EMAIL, null, "ROLE_USER"));

        user = new User();
        user.setId(USER_ID);
        user.setMustChangePassword(true);
        user.setEmail(EMAIL);

        LocalDate today = LocalDate.now();
        Set<IssueRecord> records = new HashSet<>();
        // 1) returned late, fine 10 not paid yet
        records.add(record(101L, "Returned Book", today.minusDays(30), today.minusDays(16), true, 10));
        // 2) still out and 2 days overdue
        records.add(record(102L, "Overdue Book", today.minusDays(16), today.minusDays(2), false, 0));
        // 3) still out, not due yet
        records.add(record(103L, "Current Book", today.minusDays(3), today.plusDays(11), false, 0));
        user.setIssueRecords(records);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // The librarian can find a student by typing their mobile number the way it is written down.
    @Test
    void mobileNumberSearchIgnoresSpacesAndDashes() {
        assertThat(UserService.mobileDigits("98765 43210")).isEqualTo("9876543210");
        assertThat(UserService.mobileDigits("+91-98765")).isEqualTo("9198765");
        assertThat(UserService.mobileDigits("Asha")).isNull();
        assertThat(UserService.mobileDigits("12")).isNull();   // too short to mean a phone number
    }

    // The bucket is private: the profile must carry a signed avatar link, not the stored plain URL.
    @Test
    void profileCarriesASignedAvatarLink() {
        com.example.LibraryManagement.librarymanagement.DTO.UserDTO mapped =
                new com.example.LibraryManagement.librarymanagement.DTO.UserDTO();
        mapped.setAvatar("https://b.s3.amazonaws.com/avatars/1.jpg");
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(modelMapper.map(user, com.example.LibraryManagement.librarymanagement.DTO.UserDTO.class)).thenReturn(mapped);
        when(storageService.signedUrl("https://b.s3.amazonaws.com/avatars/1.jpg"))
                .thenReturn("https://b.s3.amazonaws.com/avatars/1.jpg?X-Amz-Signature=abc");

        assertThat(userService.viewProfile().getAvatar())
                .isEqualTo("https://b.s3.amazonaws.com/avatars/1.jpg?X-Amz-Signature=abc");
    }

    @Test
    void dashboardCountsAreCorrect() {
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));

        Map<String, Object> dashboard = userService.userDashboard();

        assertThat(dashboard)
                .containsEntry("totalBooks", 3L)
                .containsEntry("booksOverdue", 1L)          // returned books are not "overdue"
                .containsEntry("totalReturnedBooks", 1L)    // based on isReturn, not on issue date
                .containsEntry("totalFine", 10L + 2 * 5L);  // unpaid fine + running overdue fine
    }

    @Test
    void paidFinesAreNotOutstanding() {
        user.getIssueRecords().stream().filter(r -> r.getId() == 101L).forEach(r -> r.setPaidFine(true));
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));

        assertThat(userService.getOutstandingFine()).isEqualTo(2 * 5L);
    }

    @Test
    void userWithHistoryCannotBeDeleted() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(issueRecordRepository.existsByUser_Id(USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> userService.deleteUser(USER_ID))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Block the user instead");
        verify(userRepository, never()).delete(any());
        verifyNoInteractions(storageService);
    }

    @Test
    void userWithoutHistoryIsDeletedWithAvatar() {
        user.setAvatar("https://bucket.s3.amazonaws.com/avatars/1.jpg");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(issueRecordRepository.existsByUser_Id(USER_ID)).thenReturn(false);

        userService.deleteUser(USER_ID);

        verify(userRepository).delete(user);
        verify(storageService).deletePhoto("https://bucket.s3.amazonaws.com/avatars/1.jpg");
    }

    // ---------------------------------------------------------------- change password

    @Test
    void wrongOldPasswordIs400NotLogout() {
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Wrong#Pass1", user.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> userService.changePassword(change("Wrong#Pass1", "Brand#New42")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Old password is incorrect");
        verify(userRepository, never()).save(any());
    }

    @Test
    void weakNewPasswordIsRejected() {
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Old#Pass11", user.getPassword())).thenReturn(true);

        assertThatThrownBy(() -> userService.changePassword(change("Old#Pass11", "abc")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageStartingWith("Password is too weak");
        verify(userRepository, never()).save(any());
    }

    @Test
    void studentCannotChangeVerifiedMobileFromProfile() {
        user.setName("Old Name");
        user.setMobileNumber("+919876543210");
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        when(modelMapper.map(user, com.example.LibraryManagement.librarymanagement.DTO.UserDTO.class))
                .thenReturn(new com.example.LibraryManagement.librarymanagement.DTO.UserDTO());

        com.example.LibraryManagement.librarymanagement.DTO.UserDTO edit = new com.example.LibraryManagement.librarymanagement.DTO.UserDTO();
        edit.setName("New Name");
        edit.setMobileNumber("+911111111111");
        userService.updateProfile(edit, null);

        assertThat(user.getName()).isEqualTo("New Name");
        assertThat(user.getMobileNumber()).isEqualTo("+919876543210");
    }

    @Test
    void strongNewPasswordIsSaved() {
        when(userRepository.getUserByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Old#Pass11", user.getPassword())).thenReturn(true);
        when(passwordEncoder.matches("Brand#New42", user.getPassword())).thenReturn(false);
        when(passwordEncoder.encode("Brand#New42")).thenReturn("hashed");

        userService.changePassword(change("Old#Pass11", "Brand#New42"));

        assertThat(user.getPassword()).isEqualTo("hashed");
        assertThat(user.isMustChangePassword()).isFalse();   // first-login lock released
        verify(userRepository).save(user);
    }

    private static ChangePasswordRequestDTO change(String oldPassword, String newPassword) {
        ChangePasswordRequestDTO dto = new ChangePasswordRequestDTO();
        dto.setOldPassword(oldPassword);
        dto.setNewPassword(newPassword);
        return dto;
    }

    private IssueRecord record(Long id, String title, LocalDate issued, LocalDate due, boolean returned, long fine) {
        Book book = new Book();
        book.setId(id);
        book.setTitle(title);

        IssueRecord r = new IssueRecord();
        r.setId(id);
        r.setUser(user);
        r.setBook(book);
        r.setIssueDate(issued);
        r.setDueDate(due);
        r.setIsReturn(returned);
        if (returned) {
            r.setReturnDate(due.plusDays(2));
        }
        r.setFine(fine);
        return r;
    }
}
