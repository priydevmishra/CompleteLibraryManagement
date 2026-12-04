package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.SmsGateMessageRequest;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SmsGateMessageResponse;
import com.example.LibraryManagement.librarymanagement.config.SmsGateProperties;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Sends SMS through the Android SMS Gateway (SMSGate) Cloud API: the SMSGate app on an Android
 * phone receives the request from the cloud and sends the SMS from that phone's SIM
 * (SIM 1 unless smsgate.api.sim-number says otherwise).
 *
 * sendSms() never throws: a failure is logged and an empty Optional is returned, so callers
 * (OTP, alerts...) decide what to do without crashing the request.
 */
@Slf4j
@Service
public class SmsService {

    private static final Pattern E164 = Pattern.compile("\\+[1-9]\\d{7,14}");

    private final RestClient restClient;
    private final SmsGateProperties properties;

    public SmsService(@Qualifier("smsGateRestClient") RestClient restClient, SmsGateProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Like {@link #sendSms} but for flows that cannot continue without the SMS (registration OTP).
     *
     * @throws IllegalStateException when SMSGate did not accept the message (the reason is in the log)
     */
    public void sendOrThrow(String phoneNumber, String message) {
        if (sendSms(phoneNumber, message).isEmpty()) {
            throw new IllegalStateException("SMSGate did not accept the SMS (see the log above)");
        }
    }

    /**
     * @return the gateway's message id and state when SMSGate accepted the message, empty otherwise
     */
    public Optional<SmsGateMessageResponse> sendSms(String phoneNumber, String message) {
        if (!properties.isConfigured()) {
            log.warn("SMS not sent: SMSGATE_USERNAME / SMSGATE_PASSWORD are not set");
            return Optional.empty();
        }
        if (message == null || message.isBlank()) {
            log.warn("SMS not sent: the message is empty");
            return Optional.empty();
        }

        String to;
        try {
            to = formatPhoneNumber(phoneNumber);
        } catch (IllegalArgumentException e) {
            log.warn("SMS not sent: {}", e.getMessage());
            return Optional.empty();
        }

        try {
            SmsGateMessageResponse response = restClient.post()
                    .uri(properties.url())
                    .headers(h -> h.setBasicAuth(properties.username(), properties.password()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(SmsGateMessageRequest.of(to, message, properties.simNumber()))
                    .retrieve()
                    .body(SmsGateMessageResponse.class);

            // the message text is not logged on purpose: it may be an OTP or a password
            log.info("SMS accepted by SMSGate for {} (SIM {}): id={}, state={}", MobileNumber.mask(to), properties.simNumber(),
                    response == null ? null : response.id(), response == null ? null : response.state());
            return Optional.ofNullable(response);

        } catch (RestClientResponseException e) {
            // the gateway answered with an error (401 wrong credentials, 400 bad request, 5xx...)
            log.error("SMSGate rejected the SMS to {}: HTTP {} {}", MobileNumber.mask(to),
                    e.getStatusCode().value(), shorten(e.getResponseBodyAsString()));
        } catch (RestClientException e) {
            // network problem, timeout, unreadable response...
            log.error("Could not reach SMSGate to send an SMS to {}: {}", MobileNumber.mask(to), e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Adds +91 to Indian numbers that have no country code:
     *   "9876543210" / "098765 43210" / "919876543210" -> "+919876543210".
     * Numbers that already start with + are kept (spaces and dashes removed).
     */
    public static String formatPhoneNumber(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            throw new IllegalArgumentException("Phone number is required");
        }
        String cleaned = phoneNumber.replaceAll("[\\s\\-()]", "");
        if (cleaned.startsWith("+")) {
            if (cleaned.startsWith("+91")) {
                return MobileNumber.normalize(cleaned);   // also checks it is a real Indian mobile
            }
            if (!E164.matcher(cleaned).matches()) {
                throw new IllegalArgumentException("Phone number is not valid: " + MobileNumber.mask(cleaned));
            }
            return cleaned;
        }
        try {
            return MobileNumber.normalize(cleaned);       // 10 digits, 0 + 10 digits, or 91 + 10 digits
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Enter a 10-digit Indian mobile number or a number starting with +country code");
        }
    }

    private static String shorten(String body) {
        if (body == null) {
            return "";
        }
        String oneLine = body.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 300 ? oneLine.substring(0, 300) + "..." : oneLine;
    }
}
