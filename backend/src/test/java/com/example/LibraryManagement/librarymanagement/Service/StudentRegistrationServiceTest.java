package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.StudentRegistrationRequestDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.MembershipPaymentRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.RateLimitExceedException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.exception.ServiceUnavailableException;
import com.example.LibraryManagement.librarymanagement.util.PasswordPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)   // the fake Redis below is not used by every test
class StudentRegistrationServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> ops;
    @Mock private SmsService sms;

    private final Map<String, String> fakeRedis = new HashMap<>();
    private StudentRegistrationService service;

    @BeforeEach
    void setUp() {
        service = new StudentRegistrationService(userRepository, passwordEncoder, redis, new ObjectMapper(), sms, "Test Library",
                new MembershipService(100, "Asia/Kolkata", mock(MembershipPaymentRepository.class), userRepository));
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("librarian@test.local", null, "ROLE_ADMIN"));

        // a tiny in-memory Redis
        when(redis.opsForValue()).thenReturn(ops);
        doAnswer(inv -> fakeRedis.put(inv.getArgument(0), inv.getArgument(1)))
                .when(ops).set(anyString(), anyString(), any(Duration.class));
        when(ops.get(anyString())).thenAnswer(inv -> fakeRedis.get(inv.<String>getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(inv -> fakeRedis.remove(inv.<String>getArgument(0)) != null);
        when(redis.getExpire(anyString())).thenReturn(300L);

        when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ---------------------------------------------------------------- step 1

    @Test
    void otpSmsLinksToTheAppWhenAFrontendUrlIsSet() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
        service.start(request("98765 43210"));
        verify(sms).sendOrThrow(eq("+919876543210"), contains("Open the app: https://app.test/login"));
    }

    @Test
    void startSendsOtpToTheNormalisedMobileAndSavesNothingYet() {
        Map<String, Object> body = service.start(request("98765 43210"));

        assertThat(body).containsEntry("mobileNumber", "+91******3210").containsKey("registrationId");
        verify(sms).sendOrThrow(eq("+919876543210"), contains("please share the number"));
        verify(userRepository, never()).save(any());
        assertThat(otpSentTo("+919876543210")).matches("\\d{6}");
    }

    @Test
    void mobileAlreadyRegisteredIsRejected() {
        when(userRepository.existsByMobileNumber("+919876543210")).thenReturn(true);

        assertThatThrownBy(() -> service.start(request("+91 98765-43210")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("mobile number is already registered");
        verifyNoInteractions(sms);
    }

    @Test
    void invalidInputIsRejected() {
        assertThatThrownBy(() -> service.start(request("12345")))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("10-digit");
        assertThatThrownBy(() -> service.start(new StudentRegistrationRequestDTO("Asha", "not-an-email", "9876543210")))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("email");
        verifyNoInteractions(sms);
    }

    @Test
    void smsFailureGives503AndForgetsTheRegistration() {
        doThrow(new IllegalStateException("gateway down")).when(sms).sendOrThrow(anyString(), anyString());

        assertThatThrownBy(() -> service.start(request("9876543210")))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThat(fakeRedis).isEmpty();
    }

    @Test
    void resendTooSoonIsRefused() {
        String id = (String) service.start(request("9876543210")).get("registrationId");

        assertThatThrownBy(() -> service.resendOtp(id))
                .isInstanceOf(RateLimitExceedException.class)
                .hasMessageContaining("seconds");
    }

    // ---------------------------------------------------------------- step 2

    @Test
    void rightOtpCreatesTheStudentWithTemporaryPassword() {
        String id = (String) service.start(request("9876543210")).get("registrationId");
        String otp = otpSentTo("+919876543210");

        Map<String, Object> body = service.verify(id, otp);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        User student = saved.getValue();
        assertThat(student.getMobileNumber()).isEqualTo("+919876543210");
        assertThat(student.getEmail()).isEqualTo("asha.verma@college.edu");
        assertThat(student.isMobileVerified()).isTrue();
        assertThat(student.isMustChangePassword()).isTrue();
        assertThat(student.getRoles()).containsExactly("ROLE_USER");
        assertThat(student.getJoinedOn()).isEqualTo(LocalDate.now(ZoneId.of("Asia/Kolkata")));   // default: today

        String temporaryPassword = (String) body.get("temporaryPassword");
        assertThat(PasswordPolicy.problems(temporaryPassword, student.getEmail())).isEmpty();
        assertThat(student.getPassword()).isEqualTo("hash:" + temporaryPassword);   // only the hash is stored
        assertThat(body).containsEntry("smsSent", true).containsEntry("userId", student.getId());
        verify(sms).sendOrThrow(eq("+919876543210"), contains(temporaryPassword));

        // used up: a second click can't create a second account
        assertThatThrownBy(() -> service.verify(id, otp)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void wrongOtpCountsDownThenLocks() {
        String id = (String) service.start(request("9876543210")).get("registrationId");
        String wrong = otpSentTo("+919876543210").equals("000000") ? "111111" : "000000";

        assertThatThrownBy(() -> service.verify(id, wrong))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("4 attempt(s) left");
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> service.verify(id, wrong)).isInstanceOf(BadRequestException.class);
        }
        assertThatThrownBy(() -> service.verify(id, wrong)).isInstanceOf(RateLimitExceedException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void accountIsStillCreatedWhenThePasswordSmsFails() {
        String id = (String) service.start(request("9876543210")).get("registrationId");
        String otp = otpSentTo("+919876543210");
        doThrow(new IllegalStateException("gateway down")).when(sms)
                .sendOrThrow(anyString(), anyString());

        Map<String, Object> body = service.verify(id, otp);

        assertThat(body).containsEntry("smsSent", false).containsKey("temporaryPassword");
        verify(userRepository).save(any());
    }

    @Test
    void emailTakenWhileWaitingForTheOtpIsCaught() {
        String id = (String) service.start(request("9876543210")).get("registrationId");
        String otp = otpSentTo("+919876543210");
        when(userRepository.existsByEmailIgnoreCase("asha.verma@college.edu")).thenReturn(true);

        assertThatThrownBy(() -> service.verify(id, otp)).isInstanceOf(ConflictException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void joiningDateTypedByTheLibrarianIsKeptThroughTheOtpStep() {
        LocalDate lastWeek = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(7);
        StudentRegistrationRequestDTO dto = request("9876543210");
        dto.setJoinedOn(lastWeek);
        String id = (String) service.start(dto).get("registrationId");

        service.verify(id, otpSentTo("+919876543210"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getJoinedOn()).isEqualTo(lastWeek);
    }

    @Test
    void joiningDateInTheFutureIsRejectedBeforeAnyOtpIsSent() {
        StudentRegistrationRequestDTO dto = request("9876543210");
        dto.setJoinedOn(LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2));

        assertThatThrownBy(() -> service.start(dto)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(sms);
    }

    // ---------------------------------------------------------------- helpers

    private static StudentRegistrationRequestDTO request(String mobile) {
        return new StudentRegistrationRequestDTO("Asha Verma", " Asha.Verma@College.edu ", mobile);
    }

    private String otpSentTo(String mobile) {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sms, atLeastOnce()).sendOrThrow(eq(mobile), text.capture());
        Matcher m = Pattern.compile("(\\d{6})").matcher(text.getValue());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
