package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.util.AppLink;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.RateLimitExceedException;
import com.example.LibraryManagement.librarymanagement.util.LoginId;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import com.example.LibraryManagement.librarymanagement.util.OtpCode;
import com.example.LibraryManagement.librarymanagement.util.PasswordPolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Forgot password, in two public steps (no login needed):
 *
 *  1. requestReset(login)             - a 6-digit OTP is sent by SMS to the account's verified mobile number.
 *  2. resetPassword(login, otp, new)  - right OTP + a strong new password = password replaced.
 *
 * Step 1 always gives the same answer, whether or not the email exists, so it cannot be used to find out
 * who is a member. The OTP lives in Redis for 10 minutes; resends need a 30 s gap (max 5), and 5 wrong
 * codes cancel the reset.
 */
@Slf4j
@Service
public class PasswordResetService {

    static final String KEY_PREFIX = "PWD_RESET:";
    static final Duration OTP_VALID = Duration.ofMinutes(10);
    static final int RESEND_COOLDOWN_SECONDS = 30;
    static final int MAX_SENDS = 5;
    static final int MAX_WRONG_ATTEMPTS = 5;

    static final String GENERIC_SENT = "If this matches an account with a verified mobile number, "
            + "an OTP has been sent to it by SMS.";
    static final String INVALID_OTP = "Invalid or expired OTP.";

    /** What waits in Redis between step 1 and step 2. */
    record ResetState(String otp, int wrongAttempts, int sends, long lastSentEpochSecond) {
    }

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final SmsService smsService;
    private final String libraryName;

    /** Web app address for links in emails and SMS (FRONTEND_URL); empty = messages carry no link. */
    @Value("${library.frontend-url:}")
    private String frontendUrl;

    public PasswordResetService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                                StringRedisTemplate redis, ObjectMapper objectMapper, SmsService smsService,
                                @Value("${library.name:City Library}") String libraryName) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.smsService = smsService;
        this.libraryName = libraryName;
    }

    // ---------------------------------------------------------------- step 1

    public Map<String, Object> requestReset(String login) {
        if (login == null || login.isBlank()) {
            throw new BadRequestException("Email or mobile number is required");
        }
        Optional<User> found = LoginId.find(userRepository, login);
        if (found.isEmpty() || found.get().isLocked() || found.get().getMobileNumber() == null) {
            log.info("Password reset requested for an account that cannot be reset by SMS");
            return genericAnswer();
        }
        User user = found.get();
        String key = key(user);
        long now = Instant.now().getEpochSecond();

        ResetState current = load(key);
        if (current != null && now - current.lastSentEpochSecond() < RESEND_COOLDOWN_SECONDS) {
            return genericAnswer();                 // the previous code is still on its way
        }
        if (current != null && current.sends() >= MAX_SENDS) {
            log.warn("Password reset SMS limit reached for {}", MobileNumber.mask(user.getMobileNumber()));
            return genericAnswer();
        }

        String otp = OtpCode.generate();
        save(key, new ResetState(otp, 0, current == null ? 1 : current.sends() + 1, now));

        String text = AppLink.sms(otp + " is your " + libraryName + " password reset code. Valid for "
                + OTP_VALID.toMinutes() + " minutes. If you did not ask for it, ignore this SMS.",
                frontendUrl, AppLink.LOGIN);
        if (smsService.sendSms(user.getMobileNumber(), text).isEmpty()) {
            log.error("Password reset OTP could not be sent to {}", MobileNumber.mask(user.getMobileNumber()));
        }
        return genericAnswer();
    }

    // ---------------------------------------------------------------- step 2

    public Map<String, Object> resetPassword(String login, String otp, String newPassword) {
        if (login == null || login.isBlank() || otp == null || otp.isBlank()
                || newPassword == null || newPassword.isEmpty()) {
            throw new BadRequestException("Email or mobile number, otp and newPassword are required");
        }
        User user = LoginId.find(userRepository, login)
                .filter(u -> !u.isLocked())
                .orElseThrow(() -> new BadRequestException(INVALID_OTP));
        String key = key(user);
        ResetState state = load(key);
        if (state == null) {
            throw new BadRequestException(INVALID_OTP);
        }
        if (state.wrongAttempts() >= MAX_WRONG_ATTEMPTS) {
            redis.delete(key);
            throw new RateLimitExceedException("Too many wrong codes. Please request a new OTP.");
        }
        if (!OtpCode.matches(state.otp(), otp)) {
            Long ttl = redis.getExpire(key);
            save(key, new ResetState(state.otp(), state.wrongAttempts() + 1, state.sends(),
                    state.lastSentEpochSecond()), Duration.ofSeconds(ttl == null || ttl < 1 ? 1 : ttl));
            throw new BadRequestException(INVALID_OTP);
        }

        // check the new password BEFORE using up the code, so a weak password does not waste the OTP
        PasswordPolicy.check(newPassword, user.getEmail());

        // only one request can delete the key, so the same code cannot be used twice
        if (!Boolean.TRUE.equals(redis.delete(key))) {
            throw new BadRequestException(INVALID_OTP);
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);

        smsService.sendSms(user.getMobileNumber(), AppLink.sms("Your " + libraryName
                + " password was just changed. If this was not you, contact the librarian immediately.",
                frontendUrl, AppLink.LOGIN));

        return Map.of("success", true, "message", "Password changed. You can log in with your new password now.");
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, Object> genericAnswer() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", GENERIC_SENT);
        body.put("expiresInSeconds", OTP_VALID.toSeconds());
        body.put("resendAfterSeconds", RESEND_COOLDOWN_SECONDS);
        return body;
    }

    private static String key(User user) {
        return KEY_PREFIX + user.getId();
    }

    private ResetState load(String key) {
        String json = redis.opsForValue().get(key);
        if (json == null) return null;
        try {
            return objectMapper.readValue(json, ResetState.class);
        } catch (JsonProcessingException e) {
            redis.delete(key);
            return null;
        }
    }

    private void save(String key, ResetState state) {
        save(key, state, OTP_VALID);
    }

    private void save(String key, ResetState state, Duration ttl) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(state), ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the password reset", e);
        }
    }
}
