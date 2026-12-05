package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.util.AppLink;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.StudentRegistrationRequestDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.RateLimitExceedException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.exception.ServiceUnavailableException;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import com.example.LibraryManagement.librarymanagement.util.OtpCode;
import com.example.LibraryManagement.librarymanagement.util.TemporaryPassword;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The librarian creates a student account at the counter, in two steps:
 *
 *  1. start()  - librarian enters name, email, mobile. An OTP is sent by SMS to the student's phone.
 *                Nothing is saved in MySQL yet; the pending registration waits in Redis for 10 minutes.
 *  2. verify() - the student tells the librarian the OTP. If it is right the account is created
 *                with a random temporary password, which is sent by SMS and shown once to the
 *                librarian. At first login the student must replace it (mustChangePassword).
 */
@Slf4j
@Service
public class StudentRegistrationService {

    static final String KEY_PREFIX = "STUDENT_REG:";
    static final Duration OTP_VALID = Duration.ofMinutes(10);
    static final int RESEND_COOLDOWN_SECONDS = 30;
    static final int MAX_SENDS = 5;
    static final int MAX_WRONG_ATTEMPTS = 5;

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");

    /** What waits in Redis between step 1 and step 2. */
    record Pending(String name, String email, String mobileNumber, String otp,
                   int wrongAttempts, int sends, long lastSentEpochSecond, String createdBy,
                   String joinedOn) {   // yyyy-MM-dd (kept as text so the Redis JSON needs no date module)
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
    private final MembershipService membershipService;

    public StudentRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                                      StringRedisTemplate redis, ObjectMapper objectMapper, SmsService smsService,
                                      @Value("${library.name:City Library}") String libraryName,
                                      MembershipService membershipService) {
        this.membershipService = membershipService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.smsService = smsService;
        this.libraryName = libraryName;
    }

    // ---------------------------------------------------------------- step 1

    public Map<String, Object> start(StudentRegistrationRequestDTO request) {
        if (request == null) {
            throw new BadRequestException("Request body is required");
        }
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.length() < 2 || name.length() > 100) {
            throw new BadRequestException("Name must be 2 to 100 characters");
        }
        String email = request.getEmail() == null ? "" : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(email).matches()) {
            throw new BadRequestException("Enter a valid email address");
        }
        String mobile = MobileNumber.normalize(request.getMobileNumber());
        String joinedOn = membershipService.validJoinedOn(request.getJoinedOn()).toString();
        checkNotTaken(email, mobile);

        String id = UUID.randomUUID().toString();
        String otp = OtpCode.generate();
        String admin = SecurityContextHolder.getContext().getAuthentication().getName();
        Pending pending = new Pending(name, email, mobile, otp, 0, 1, Instant.now().getEpochSecond(), admin, joinedOn);
        save(id, pending, OTP_VALID);

        try {
            smsService.sendOrThrow(mobile, otpMessage(otp));
        } catch (Exception e) {
            log.error("Could not send registration OTP to {}", MobileNumber.mask(mobile), e);
            redis.delete(KEY_PREFIX + id);
            throw new ServiceUnavailableException("Could not send the OTP SMS. Please try again in a moment.");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", "OTP sent to the student's mobile. Ask the student for the code.");
        body.put("registrationId", id);
        body.put("mobileNumber", MobileNumber.mask(mobile));
        body.put("expiresInSeconds", OTP_VALID.toSeconds());
        body.put("resendAfterSeconds", RESEND_COOLDOWN_SECONDS);
        return body;
    }

    public Map<String, Object> resendOtp(String registrationId) {
        Pending p = load(registrationId);
        long waited = Instant.now().getEpochSecond() - p.lastSentEpochSecond();
        if (waited < RESEND_COOLDOWN_SECONDS) {
            throw new RateLimitExceedException("Please wait " + (RESEND_COOLDOWN_SECONDS - waited)
                    + " seconds before sending another OTP.");
        }
        if (p.sends() >= MAX_SENDS) {
            redis.delete(KEY_PREFIX + registrationId);
            throw new RateLimitExceedException("Too many OTPs sent. Please start the registration again later.");
        }

        String otp = OtpCode.generate();
        Pending updated = new Pending(p.name(), p.email(), p.mobileNumber(), otp, 0, p.sends() + 1,
                Instant.now().getEpochSecond(), p.createdBy(), p.joinedOn());
        save(registrationId, updated, OTP_VALID);   // a new code gets a fresh 10 minutes

        try {
            smsService.sendOrThrow(p.mobileNumber(), otpMessage(otp));
        } catch (Exception e) {
            log.error("Could not resend registration OTP to {}", MobileNumber.mask(p.mobileNumber()), e);
            throw new ServiceUnavailableException("Could not send the OTP SMS. Please try again in a moment.");
        }
        return Map.of("success", true, "message", "A new OTP was sent to " + MobileNumber.mask(p.mobileNumber()),
                "expiresInSeconds", OTP_VALID.toSeconds(), "resendAfterSeconds", RESEND_COOLDOWN_SECONDS);
    }

    // ---------------------------------------------------------------- step 2

    @CacheEvict(value = {"userList", "userById"}, allEntries = true)
    public Map<String, Object> verify(String registrationId, String otp) {
        Pending p = load(registrationId);
        String key = KEY_PREFIX + registrationId;

        if (p.wrongAttempts() >= MAX_WRONG_ATTEMPTS) {
            redis.delete(key);
            throw new RateLimitExceedException("Too many wrong codes. Please start the registration again.");
        }
        if (otp == null || !OtpCode.matches(p.otp(), otp)) {
            int wrong = p.wrongAttempts() + 1;
            Long ttl = redis.getExpire(key);
            save(registrationId, new Pending(p.name(), p.email(), p.mobileNumber(), p.otp(), wrong, p.sends(),
                    p.lastSentEpochSecond(), p.createdBy(), p.joinedOn()), Duration.ofSeconds(ttl == null || ttl < 1 ? 1 : ttl));
            int left = MAX_WRONG_ATTEMPTS - wrong;
            throw new BadRequestException(left > 0
                    ? "Wrong OTP. " + left + " attempt(s) left."
                    : "Wrong OTP. No attempts left, please start the registration again.");
        }

        // Only one request can delete the key, so a double-click can't create two accounts.
        if (!Boolean.TRUE.equals(redis.delete(key))) {
            throw new ConflictException("This registration was already completed or has expired.");
        }
        checkNotTaken(p.email(), p.mobileNumber());   // another librarian may have used them meanwhile

        String temporaryPassword = TemporaryPassword.generate(p.email());
        User user = new User();
        user.setName(p.name());
        user.setEmail(p.email());
        user.setMobileNumber(p.mobileNumber());
        user.setMobileVerified(true);
        // registrations started before joinedOn existed (or an empty value) start today
        user.setJoinedOn(p.joinedOn() == null ? membershipService.today() : LocalDate.parse(p.joinedOn()));
        user.setMustChangePassword(true);
        user.setRoles(Set.of("ROLE_USER"));
        user.setPassword(passwordEncoder.encode(temporaryPassword));
        User saved = userRepository.save(user);

        boolean smsSent = true;
        try {
            smsService.sendOrThrow(saved.getMobileNumber(), AppLink.sms("Welcome to " + libraryName
                    + "! Your account is ready. Login: " + saved.getEmail() + " Temporary password: "
                    + temporaryPassword + " You will be asked to change it when you first log in.",
                    frontendUrl, AppLink.LOGIN));
        } catch (Exception e) {
            // the account exists; the librarian still sees the password below and can hand it over
            smsSent = false;
            log.error("Account created but the temporary-password SMS failed for {}", MobileNumber.mask(saved.getMobileNumber()), e);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", smsSent
                ? "Student account created. The temporary password was sent to the student's mobile."
                : "Student account created, but the SMS could not be sent. Give the temporary password to the student.");
        body.put("userId", saved.getId());
        body.put("name", saved.getName());
        body.put("email", saved.getEmail());
        body.put("mobileNumber", saved.getMobileNumber());
        body.put("temporaryPassword", temporaryPassword);   // shown ONCE to the librarian, never stored in plain text
        body.put("smsSent", smsSent);
        return body;
    }

    // ---------------------------------------------------------------- helpers

    private void checkNotTaken(String email, String mobile) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A user with this email already exists");
        }
        if (userRepository.existsByMobileNumber(mobile)) {
            throw new ConflictException("This mobile number is already registered");
        }
    }

    private String otpMessage(String otp) {
        return AppLink.sms("Hi, for your " + libraryName + " registration, please share the number " + otp
                + " with the librarian within the next " + OTP_VALID.toMinutes() + " mins.",
                frontendUrl, AppLink.LOGIN);
    }



    private Pending load(String registrationId) {
        String json = redis.opsForValue().get(KEY_PREFIX + registrationId);
        if (json == null) {
            throw new ResourceNotFoundException("Registration", "id", registrationId
                    + " (it expired or was already completed - start again)");
        }
        try {
            return objectMapper.readValue(json, Pending.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupt registration data in Redis", e);
        }
    }

    private void save(String registrationId, Pending pending, Duration ttl) {
        try {
            redis.opsForValue().set(KEY_PREFIX + registrationId, objectMapper.writeValueAsString(pending), ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the registration", e);
        }
    }
}
