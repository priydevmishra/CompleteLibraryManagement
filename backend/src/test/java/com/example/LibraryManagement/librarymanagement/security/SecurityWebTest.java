package com.example.LibraryManagement.librarymanagement.security;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.IssueStatus;
import com.example.LibraryManagement.librarymanagement.DTO.MessageResponse;
import com.example.LibraryManagement.librarymanagement.DTO.UserDTO;
import org.springframework.data.domain.Page;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SavedBookResponseDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Service.*;
import com.example.LibraryManagement.librarymanagement.config.CORSConfig;
import com.example.LibraryManagement.librarymanagement.config.SecurityConfig;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Runs the real controllers + SecurityConfig + JWT filter + GlobalExceptionHandler,
 * with all services mocked. No database, Redis or AWS needed.
 */
@WebMvcTest
@Import({SecurityConfig.class, CORSConfig.class})
class SecurityWebTest {

    private static final UUID USER_5 = UUID.fromString("00000000-0000-0000-0000-000000000005");

    @Autowired private MockMvc mvc;

    @MockitoBean private BookService bookService;
    @MockitoBean private UserService userService;
    @MockitoBean private IssueRecordService issueRecordService;
    @MockitoBean private CategoryService categoryService;
    @MockitoBean private NotificationService notificationService;
    @MockitoBean private AuthenticationService authenticationService;
    @MockitoBean private FineService fineService;
    @MockitoBean private MembershipService membershipService;
    @MockitoBean private MonthlyDuesReminderService monthlyDuesReminderService;
    @MockitoBean private PasswordResetService passwordResetService;
    @MockitoBean private StudentRegistrationService studentRegistrationService;
    @MockitoBean private SmsService smsService;
    @MockitoBean private JWTService jwtService;
    @MockitoBean private UserDetailsService userDetailsService;

    // ------------------------------------------------------------------
    /** Default origins from application.properties (CORS_ALLOWED_ORIGINS not set): localhost:5173 is allowed. */
    @Nested
    class Cors {

        @Test
        void preflightFromAllowedOriginIsAnsweredWithoutLogin() throws Exception {
            mvc.perform(options("/api/v1/issues")
                            .header("Origin", "http://localhost:5173")
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void preflightFromTheVercelFrontendIsAllowedByDefault() throws Exception {
            mvc.perform(options("/api/v1/auth/login")
                            .header("Origin", "https://completelibrarymanagement.vercel.app")
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "https://completelibrarymanagement.vercel.app"));
        }

        @Test
        void preflightFromOtherOriginIsRejected() throws Exception {
            mvc.perform(options("/api/v1/issues")
                            .header("Origin", "https://evil.example")
                            .header("Access-Control-Request-Method", "POST"))
                    .andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }

        @Test
        void normalResponseCarriesTheCorsHeader() throws Exception {
            mvc.perform(get("/api/v1/books/trending").header("Origin", "http://localhost:5173"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        }
    }

    // ------------------------------------------------------------------
    @Nested
    class NotLoggedIn {

        @Test
        void protectedEndpointReturns401Json() throws Exception {
            mvc.perform(get("/api/v1/books"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.path").value("/api/v1/books"));
            verifyNoInteractions(bookService);
        }

        @Test
        void adminEndpointReturns401() throws Exception {
            mvc.perform(delete("/api/v1/books/1")).andExpect(status().isUnauthorized());
            verifyNoInteractions(bookService);
        }

        @Test
        void publicEndpointIsOpen() throws Exception {
            mvc.perform(get("/api/v1/books/trending")).andExpect(status().isOk());
            mvc.perform(get("/api/v1/books/recent")).andExpect(status().isOk());
            mvc.perform(get("/api/v1/categories/top")).andExpect(status().isOk());
        }

        @Test
        void publicSelfSignupIsGone() throws Exception {
            mvc.perform(multipart("/api/v1/auth/register").file("data", "{}".getBytes()))
                    .andExpect(status().isNotFound());
            verifyNoInteractions(authenticationService);
        }

        @Test
        void testSmsNeedsLogin() throws Exception {
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"9876543210\",\"message\":\"hi\"}"))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(smsService);
        }

        @Test
        void creatingStudentsNeedsLogin() throws Exception {
            mvc.perform(post("/api/v1/users/registrations").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(studentRegistrationService);
        }

        @Test
        void publicPathsAreOpenForGetOnly() throws Exception {
            mvc.perform(post("/api/v1/books/trending")).andExpect(status().isUnauthorized());
        }

        @Test
        void publicPathsAnswerHeadForUptimeMonitors() throws Exception {
            mvc.perform(head("/api/v1/categories/top")).andExpect(status().isOk());
            mvc.perform(head("/api/v1/books/recent")).andExpect(status().isOk());
            mvc.perform(head("/api/v1/books/trending")).andExpect(status().isOk());
            // HEAD does not open anything else
            mvc.perform(head("/api/v1/books")).andExpect(status().isUnauthorized());
        }

        @Test
        void adminsPathNeedsLogin() throws Exception {
            mvc.perform(multipart("/api/v1/admins").file("data", "{}".getBytes()))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(authenticationService);
        }

        @Test
        void forgotPasswordIsPublic() throws Exception {
            when(passwordResetService.requestReset("asha@test.local")).thenReturn(Map.of("success", true));
            mvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"asha@test.local\"}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.success").value(true));
        }

        @Test
        void forgotPasswordTakesAMobileNumberInTheLoginField() throws Exception {
            when(passwordResetService.requestReset("98765 43210")).thenReturn(Map.of("success", true));
            mvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"login\":\"98765 43210\"}"))
                    .andExpect(status().isAccepted());
        }

        @Test
        void resetPasswordIsPublic() throws Exception {
            when(passwordResetService.resetPassword("asha@test.local", "123456", "Shelf#Reader2026"))
                    .thenReturn(Map.of("success", true));
            mvc.perform(post("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"asha@test.local\",\"otp\":\"123456\",\"newPassword\":\"Shelf#Reader2026\"}"))
                    .andExpect(status().isOk());
        }

        @Test
        void membershipNeedsLogin() throws Exception {
            mvc.perform(get("/api/v1/users/me/membership")).andExpect(status().isUnauthorized());
            mvc.perform(post("/api/v1/users/payment-reminders")).andExpect(status().isUnauthorized());
        }
    }

    // ------------------------------------------------------------------
    // These all succeeded for any logged-in user before @EnableMethodSecurity was added.

    @Nested
    @WithMockUser(username = "student@test.local", roles = "USER")
    class NormalUserIsBlockedFromAdminActions {

        @Test
        void cannotDeleteBook() throws Exception {
            mvc.perform(delete("/api/v1/books/1"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
            verifyNoInteractions(bookService);
        }

        @Test
        void cannotChangeStock() throws Exception {
            mvc.perform(patch("/api/v1/books/1/stock").contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(bookService);
        }

        @Test
        void cannotDeleteUser() throws Exception {
            mvc.perform(delete("/api/v1/users/" + USER_5 )).andExpect(status().isForbidden());
            verifyNoInteractions(userService);
        }

        @Test
        void cannotBlockUser() throws Exception {
            mvc.perform(put("/api/v1/users/" + USER_5 + "/block")).andExpect(status().isForbidden());
            verifyNoInteractions(userService);
        }

        @Test
        void cannotListAllUsers() throws Exception {
            mvc.perform(get("/api/v1/users")).andExpect(status().isForbidden());
            verifyNoInteractions(userService);
        }

        @Test
        void cannotDeleteCategory() throws Exception {
            mvc.perform(delete("/api/v1/categories/3")).andExpect(status().isForbidden());
            verifyNoInteractions(categoryService);
        }

        @Test
        void cannotSeeWhoBorrowedABook() throws Exception {
            mvc.perform(get("/api/v1/issues").param("bookId", "1")).andExpect(status().isForbidden());
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void cannotSeeAllOverdueRecords() throws Exception {
            mvc.perform(get("/api/v1/issues").param("status", "overdue")).andExpect(status().isForbidden());
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void cannotSendNotifications() throws Exception {
            mvc.perform(post("/api/v1/notifications").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"x@test.local\",\"message\":\"m\",\"type\":\"t\",\"title\":\"t\"}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(notificationService);
        }

        @Test
        void cannotRecordFinePayments() throws Exception {
            mvc.perform(post("/api/v1/users/" + USER_5 + "/fines/collect")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/issues/9/fine/collect")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/users/" + USER_5 + "/fines")).andExpect(status().isForbidden());
            verifyNoInteractions(fineService);
        }

        @Test
        void canSeeOwnMembership() throws Exception {
            when(membershipService.myMembership()).thenReturn(Map.of("amountDue", 200));
            mvc.perform(get("/api/v1/users/me/membership"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amountDue").value(200));
        }

        @Test
        void cannotCollectMembershipOrSendPaymentReminders() throws Exception {
            mvc.perform(get("/api/v1/users/" + USER_5 + "/membership")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users/" + USER_5 + "/membership/collect")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/users/membership/pending")).andExpect(status().isForbidden());
            mvc.perform(put("/api/v1/users/" + USER_5 + "/membership/joined-on").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"joinedOn\":\"2026-07-17\"}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users/payment-reminders")).andExpect(status().isForbidden());
            verifyNoInteractions(membershipService, monthlyDuesReminderService);
        }

        @Test
        void canSeeOwnFines() throws Exception {
            when(fineService.myFines()).thenReturn(Map.of("fine", 620, "canBorrow", false));
            mvc.perform(get("/api/v1/users/me/fine"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.canBorrow").value(false));
        }

        // Books are issued and taken back only by the librarian, at the counter.
        @Test
        void cannotIssueBooks() throws Exception {
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON).content("{\"bookId\":12}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userId\":\"" + USER_5 + "\",\"bookId\":12}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void cannotMarkABookReturned() throws Exception {
            mvc.perform(post("/api/v1/issues/7/return")).andExpect(status().isForbidden());
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void cannotSendTestSms() throws Exception {
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"9876543210\",\"message\":\"hi\"}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(smsService);
        }

        @Test
        void cannotCreateStudents() throws Exception {
            mvc.perform(post("/api/v1/users/registrations").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"x\",\"email\":\"x@test.local\",\"mobileNumber\":\"9876543210\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users/registrations/abc/verify").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"otp\":\"123456\"}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(studentRegistrationService);
        }

        @Test
        void cannotSendReminders() throws Exception {
            mvc.perform(post("/api/v1/issues/7/reminder")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/issues/reminders")).andExpect(status().isForbidden());
            verifyNoInteractions(notificationService);
        }

        @Test
        void canSeeOwnIssuesWithStatusFilter() throws Exception {
            when(issueRecordService.myIssues(eq(IssueStatus.ACTIVE), isNull(), any())).thenReturn(Page.empty());
            mvc.perform(get("/api/v1/issues/me").param("status", "active"))
                    .andExpect(status().isOk());
            verify(issueRecordService).myIssues(eq(IssueStatus.ACTIVE), isNull(), any());
        }

        @Test
        void unknownStatusIs400() throws Exception {
            mvc.perform(get("/api/v1/issues/me").param("status", "lost"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Invalid status")));
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void changePasswordReturnsJsonNotPlainText() throws Exception {
            mvc.perform(put("/api/v1/users/me/password").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"oldPassword\":\"a\",\"newPassword\":\"b\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));
        }

        @Test
        void oldUrlsAreGone() throws Exception {
            mvc.perform(get("/books")).andExpect(status().isNotFound());
            mvc.perform(get("/users/profile")).andExpect(status().isNotFound());
        }

        @Test
        void cannotRegisterAdmins() throws Exception {
            mvc.perform(multipart("/api/v1/admins")
                            .file("data", "{\"name\":\"x\",\"email\":\"x@test.local\",\"password\":\"p\"}".getBytes())
                    )
                    .andExpect(status().isForbidden());
            verifyNoInteractions(authenticationService);
        }

        @Test
        void canStillUseOwnEndpoints() throws Exception {
            when(userService.viewProfile()).thenReturn(new UserDTO(UUID.randomUUID(), "Student", null, "student@test.local", null, Set.of("ROLE_USER"), false));
            mvc.perform(get("/api/v1/users/me"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value("student@test.local"));
        }

    }

    // ------------------------------------------------------------------
    @Nested
    @WithMockUser(username = "admin@test.local", roles = {"ADMIN", "USER"})
    class AdminUser {

        @Test
        void issuesABookToAStudent() throws Exception {
            when(issueRecordService.issueTheBook(USER_5, 12L)).thenReturn(new MessageResponse("ok", 200, null, true));
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userId\":\"" + USER_5 + "\",\"bookId\":12}"))
                    .andExpect(status().isCreated());
            verify(issueRecordService).issueTheBook(USER_5, 12L);
        }

        @Test
        void issuingNeedsBothStudentAndBook() throws Exception {
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON).content("{\"bookId\":12}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userId\":\"" + USER_5 + "\"}"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(issueRecordService);
        }

        @Test
        void refusedIssueGives409WithReason() throws Exception {
            when(issueRecordService.issueTheBook(USER_5, 12L)).thenThrow(new ConflictException(
                    "Asha cannot borrow books: the unpaid fine is ₹620, which is more than the ₹500 limit."));
            mvc.perform(post("/api/v1/issues").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userId\":\"" + USER_5 + "\",\"bookId\":12}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("₹500 limit")));
        }

        @Test
        void marksABookReturned() throws Exception {
            when(issueRecordService.returnTheBook(7L)).thenReturn(Map.of("success", true, "fine", 0L));
            mvc.perform(post("/api/v1/issues/7/return")).andExpect(status().isOk());
            verify(issueRecordService).returnTheBook(7L);
        }

        @Test
        void canSeePendingFeesAndCorrectAJoiningDate() throws Exception {
            when(membershipService.pendingFees()).thenReturn(Map.of("count", 2));
            mvc.perform(get("/api/v1/users/membership/pending"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(2));

            when(membershipService.changeJoinedOn(USER_5, java.time.LocalDate.of(2026, 7, 17)))
                    .thenReturn(Map.of("joinedOn", "2026-07-17"));
            mvc.perform(put("/api/v1/users/" + USER_5 + "/membership/joined-on").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"joinedOn\":\"2026-07-17\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.joinedOn").value("2026-07-17"));
        }

        @Test
        void canCollectMembershipAndSendPaymentReminders() throws Exception {
            when(membershipService.collect(USER_5, 3)).thenReturn(Map.of("amountCollected", 300));
            mvc.perform(post("/api/v1/users/" + USER_5 + "/membership/collect")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"months\":3}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amountCollected").value(300));

            when(membershipService.collect(USER_5, null)).thenReturn(Map.of("amountCollected", 100));
            mvc.perform(post("/api/v1/users/" + USER_5 + "/membership/collect"))
                    .andExpect(status().isOk());

            when(monthlyDuesReminderService.remindAll()).thenReturn(Map.of("studentsReminded", 4));
            mvc.perform(post("/api/v1/users/payment-reminders"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.studentsReminded").value(4));
        }

        @Test
        void canDeleteBook() throws Exception {
            when(bookService.deleteBook(1L)).thenReturn(new SavedBookResponseDTO("deleted", "T", "A", true));
            mvc.perform(delete("/api/v1/books/1")).andExpect(status().isOk());
            verify(bookService).deleteBook(1L);
        }

        @Test
        void canBlockUser() throws Exception {
            when(userService.blockUser(USER_5)).thenReturn(Map.of("success", true));
            mvc.perform(put("/api/v1/users/" + USER_5 + "/block")).andExpect(status().isOk());
            verify(userService).blockUser(USER_5);
        }

        @Test
        void canCollectCashFine() throws Exception {
            when(fineService.collectAll(USER_5)).thenReturn(Map.of("success", true, "amountCollected", 620));
            mvc.perform(post("/api/v1/users/" + USER_5 + "/fines/collect"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amountCollected").value(620));
            verify(fineService).collectAll(USER_5);
        }

        @Test
        void canCollectFineOfOneIssue() throws Exception {
            when(fineService.collectOne(9L)).thenReturn(Map.of("success", true));
            mvc.perform(post("/api/v1/issues/9/fine/collect")).andExpect(status().isOk());
            verify(fineService).collectOne(9L);
        }

        @Test
        void librarianCreatesStudentInTwoSteps() throws Exception {
            when(studentRegistrationService.start(any())).thenReturn(Map.of("registrationId", "reg-1"));
            mvc.perform(post("/api/v1/users/registrations").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Asha\",\"email\":\"asha@test.local\",\"mobileNumber\":\"9876543210\"}"))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.registrationId").value("reg-1"));

            when(studentRegistrationService.verify("reg-1", "123456")).thenReturn(Map.of("success", true));
            mvc.perform(post("/api/v1/users/registrations/reg-1/verify").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"otp\":\"123456\"}"))
                    .andExpect(status().isCreated());
            verify(studentRegistrationService).verify("reg-1", "123456");
        }

        @Test
        void adminCanSendTestSms() throws Exception {
            when(smsService.sendSms("+919876543210", "Hello from the library")).thenReturn(java.util.Optional.of(
                    new com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SmsGateMessageResponse("abc123", "Pending", null)));
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"98765 43210\",\"message\":\"Hello from the library\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value("abc123"))
                    .andExpect(jsonPath("$.state").value("Pending"))
                    .andExpect(jsonPath("$.phoneNumber").value("+91******3210"));
        }

        @Test
        void testSmsReportsGatewayFailureAndBadInput() throws Exception {
            when(smsService.sendSms(any(), any())).thenReturn(java.util.Optional.empty());
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"9876543210\",\"message\":\"hi\"}"))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.success").value(false));
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"12345\",\"message\":\"hi\"}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/api/sms/test").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneNumber\":\"9876543210\",\"message\":\"\"}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void badUuidInPathIs400() throws Exception {
            mvc.perform(get("/api/v1/users/42")).andExpect(status().isBadRequest());
        }

        @Test
        void conflictBecomes409() throws Exception {
            when(bookService.deleteBook(1L)).thenThrow(new ConflictException("This book has issue history"));
            mvc.perform(delete("/api/v1/books/1"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("This book has issue history"));
        }

        @Test
        void notFoundBecomes404() throws Exception {
            when(bookService.getBookById(99L)).thenThrow(new ResourceNotFoundException("Book", "Id", "99"));
            mvc.perform(get("/api/v1/books/99"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        void unexpectedErrorDoesNotLeakInternals() throws Exception {
            when(bookService.getBookById(1L)).thenThrow(new NullPointerException("secret internal detail"));
            mvc.perform(get("/api/v1/books/1"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Something went wrong. Please try again later."));
        }
    }

    // ------------------------------------------------------------------
    // Goes through the real JWT filter (not @WithMockUser).
    @Nested
    class JwtFilter {

        private User user(boolean locked) {
            User u = new User();
            u.setId(UUID.randomUUID());
            u.setEmail("student@test.local");
            u.setPassword("hash");
            u.setRoles(Set.of("ROLE_USER"));
            u.setLocked(locked);
            return u;
        }

        private void tokenBelongsTo(User u) {
            when(jwtService.extractEmail("valid-token")).thenReturn(u.getEmail());
            when(userDetailsService.loadUserByUsername(u.getEmail())).thenReturn(u);
            when(jwtService.isTokenValid(eq("valid-token"), any())).thenReturn(true);
        }

        @Test
        void activeUserWithValidTokenGetsIn() throws Exception {
            tokenBelongsTo(user(false));
            when(userService.viewProfile()).thenReturn(new UserDTO());
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isOk());
        }

        @Test
        void blockedUserIsRejectedEvenWithValidToken() throws Exception {
            tokenBelongsTo(user(true));
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(userService);
        }

        @Test
        void revokedOrExpiredTokenIsRejected() throws Exception {
            User u = user(false);
            when(jwtService.extractEmail("old-token")).thenReturn(u.getEmail());
            when(userDetailsService.loadUserByUsername(u.getEmail())).thenReturn(u);
            when(jwtService.isTokenValid(eq("old-token"), any())).thenReturn(false);

            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer old-token"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void tokenOfDeletedUserGives401NotServerError() throws Exception {
            when(jwtService.extractEmail("valid-token")).thenReturn("gone@test.local");
            when(userDetailsService.loadUserByUsername("gone@test.local"))
                    .thenThrow(new org.springframework.security.core.userdetails.UsernameNotFoundException("gone"));

            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void temporaryPasswordUserIsLockedOutOfEverythingElse() throws Exception {
            User u = user(false);
            u.setMustChangePassword(true);
            tokenBelongsTo(u);

            mvc.perform(get("/api/v1/books").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
            mvc.perform(put("/api/v1/users/me").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(bookService);
        }

        @Test
        void temporaryPasswordUserCanSeeProfileAndChangePassword() throws Exception {
            User u = user(false);
            u.setMustChangePassword(true);
            tokenBelongsTo(u);
            when(userService.viewProfile()).thenReturn(new UserDTO());

            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isOk());
            mvc.perform(put("/api/v1/users/me/password").header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"oldPassword\":\"Temp#Pass9\",\"newPassword\":\"Mine#Pass42\"}"))
                    .andExpect(status().isOk());
            verify(userService).changePassword(any());
        }

        @Test
        void logoutRevokesTheToken() throws Exception {
            mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer some-token"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true));
            verify(jwtService).blacklistToken("some-token");
        }

        @Test
        void logoutWithoutTokenIs400() throws Exception {
            mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isBadRequest());
            verify(jwtService, never()).blacklistToken(anyString());
        }
    }
}
