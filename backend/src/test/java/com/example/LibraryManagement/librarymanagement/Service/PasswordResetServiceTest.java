package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SmsGateMessageResponse;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.RateLimitExceedException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.AdditionalMatchers.and;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PasswordResetServiceTest {

    private static final String EMAIL = "asha@test.local";
    private static final String MOBILE = "+919876543210";
    private static final String STRONG = "Shelf#Reader2026";

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> ops;
    @Mock private SmsService sms;

    private final Map<String, String> fakeRedis = new HashMap<>();
    private PasswordResetService service;
    private User student;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(userRepository, passwordEncoder, redis, new ObjectMapper(), sms, "Test Library");

        student = new User();
        student.setId(UUID.randomUUID());
        student.setEmail(EMAIL);
        student.setMobileNumber(MOBILE);
        student.setPassword("old-hash");
        student.setMustChangePassword(true);
        when(userRepository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(student));
        when(userRepository.findByMobileNumber(anyString())).thenReturn(Optional.empty());
        when(userRepository.findByMobileNumber(MOBILE)).thenReturn(Optional.of(student));
        when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));

        when(redis.opsForValue()).thenReturn(ops);
        doAnswer(inv -> fakeRedis.put(inv.getArgument(0), inv.getArgument(1)))
                .when(ops).set(anyString(), anyString(), any(Duration.class));
        when(ops.get(anyString())).thenAnswer(inv -> fakeRedis.get(inv.<String>getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(inv -> fakeRedis.remove(inv.<String>getArgument(0)) != null);
        when(redis.getExpire(anyString())).thenReturn(300L);

        when(sms.sendSms(anyString(), anyString()))
                .thenReturn(Optional.of(new SmsGateMessageResponse("id-1", "Pending", List.of())));
    }

    @Test
    void unknownEmailGetsTheSameAnswerAndNoSms() {
        Map<String, Object> known = service.requestReset(EMAIL);
        reset(sms);
        Map<String, Object> unknown = service.requestReset("nobody@test.local");

        assertThat(unknown).isEqualTo(known);
        verifyNoInteractions(sms);
    }

    @Test
    void blockedOrNoMobileAccountsGetNoSms() {
        student.setLocked(true);
        service.requestReset(EMAIL);
        student.setLocked(false);
        student.setMobileNumber(null);
        service.requestReset(EMAIL);

        verifyNoInteractions(sms);
    }

    @Test
    void otpIsSentBySmsToTheVerifiedMobile() {
        service.requestReset("  ASHA@test.local ".trim().toLowerCase());

        assertThat(sentOtp()).matches("\\d{6}");
    }

    @Test
    void resendWithinCooldownSendsNothingNew() {
        service.requestReset(EMAIL);
        service.requestReset(EMAIL);

        verify(sms, times(1)).sendSms(eq(MOBILE), anyString());
    }

    @Test
    void smsMessagesLinkToTheAppWhenAFrontendUrlIsSet() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test/");
        service.requestReset(EMAIL);
        verify(sms).sendSms(eq(MOBILE), contains("Open the app: https://app.test/login"));

        service.resetPassword(EMAIL, sentOtp(), STRONG);
        verify(sms).sendSms(eq(MOBILE), and(contains("password was just changed"), contains("https://app.test/login")));
    }

    @Test
    void rightOtpAndStrongPasswordChangesIt() {
        service.requestReset(EMAIL);

        Map<String, Object> result = service.resetPassword(EMAIL, sentOtp(), STRONG);

        assertThat(result).containsEntry("success", true);
        assertThat(student.getPassword()).isEqualTo("hash:" + STRONG);
        assertThat(student.isMustChangePassword()).isFalse();
        verify(userRepository).save(student);
        assertThat(fakeRedis).isEmpty();
        // a security notice goes to the phone too
        verify(sms).sendSms(eq(MOBILE), contains("password was just changed"));
    }

    @Test
    void codeWorksOnlyOnce() {
        service.requestReset(EMAIL);
        String otp = sentOtp();
        service.resetPassword(EMAIL, otp, STRONG);

        assertThatThrownBy(() -> service.resetPassword(EMAIL, otp, STRONG))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_OTP);
    }

    @Test
    void wrongCodeIs400AndFiveWrongCodesCancelTheReset() {
        service.requestReset(EMAIL);
        String otp = sentOtp();
        String wrong = otp.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < PasswordResetService.MAX_WRONG_ATTEMPTS; i++) {
            assertThatThrownBy(() -> service.resetPassword(EMAIL, wrong, STRONG))
                    .isInstanceOf(BadRequestException.class);
        }
        assertThatThrownBy(() -> service.resetPassword(EMAIL, otp, STRONG))
                .isInstanceOf(RateLimitExceedException.class);
        assertThat(fakeRedis).isEmpty();
        verify(userRepository, never()).save(any());
    }

    @Test
    void weakPasswordIsRejectedWithoutWastingTheCode() {
        service.requestReset(EMAIL);
        String otp = sentOtp();

        assertThatThrownBy(() -> service.resetPassword(EMAIL, otp, "password1"))
                .isInstanceOf(BadRequestException.class);
        assertThat(service.resetPassword(EMAIL, otp, STRONG)).containsEntry("success", true);
    }

    @Test
    void unknownEmailOrMissingFieldsAre400() {
        assertThatThrownBy(() -> service.resetPassword("nobody@test.local", "123456", STRONG))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_OTP);
        assertThatThrownBy(() -> service.resetPassword(EMAIL, null, STRONG)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.requestReset(" ")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void resetWorksWithTheMobileNumberInsteadOfTheEmail() {
        service.requestReset("098765 43210");
        String otp = sentOtp();

        Map<String, Object> result = service.resetPassword("+91 98765-43210", otp, STRONG);

        assertThat(result).containsEntry("success", true);
        assertThat(student.getPassword()).isEqualTo("hash:" + STRONG);
    }

    @Test
    void unknownOrInvalidMobileGetsTheSameAnswerAndNoSms() {
        Map<String, Object> known = service.requestReset("9876543210");
        reset(sms);

        assertThat(service.requestReset("9123456789")).isEqualTo(known);
        assertThat(service.requestReset("12345")).isEqualTo(known);
        verifyNoInteractions(sms);
    }

    private String sentOtp() {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sms, atLeastOnce()).sendSms(eq(MOBILE), text.capture());
        Matcher m = Pattern.compile("(\\d{6}) is your").matcher(text.getAllValues().get(0));
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
