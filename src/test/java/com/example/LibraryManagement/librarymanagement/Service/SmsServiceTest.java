package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SmsGateMessageResponse;
import com.example.LibraryManagement.librarymanagement.config.SmsGateProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SmsServiceTest {

    private static final String URL = "https://api.sms-gate.app/3rdparty/v1/message";

    private MockRestServiceServer server;
    private SmsService smsService;

    @BeforeEach
    void setUp() {
        smsService = service(new SmsGateProperties(URL, "gate-user", "gate-pass", Duration.ofSeconds(5), Duration.ofSeconds(15), 1));
    }

    private SmsService service(SmsGateProperties properties) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        return new SmsService(builder.build(), properties);
    }

    @Test
    void sendsTheSmsGatePayloadWithBasicAuth() {
        String basic = "Basic " + Base64.getEncoder().encodeToString("gate-user:gate-pass".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, basic))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        { "textMessage": { "text": "Your OTP is 123456" }, "phoneNumbers": ["+919876543210"], "simNumber": 1 }
                        """, true))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("""
                        { "id": "PyDmBQZZXYmyxMwED8Fzy", "state": "Pending", "isHashed": false,
                          "recipients": [ { "phoneNumber": "+919876543210", "state": "Pending" } ] }
                        """));

        Optional<SmsGateMessageResponse> response = smsService.sendSms("98765 43210", "Your OTP is 123456");

        assertThat(response).isPresent();
        assertThat(response.get().id()).isEqualTo("PyDmBQZZXYmyxMwED8Fzy");
        assertThat(response.get().state()).isEqualTo("Pending");
        assertThat(response.get().recipients()).singleElement()
                .satisfies(r -> assertThat(r.phoneNumber()).isEqualTo("+919876543210"));
        server.verify();
    }

    @Test
    void wrongCredentialsAreLoggedNotThrown() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"message\":\"Unauthorized\"}"));

        assertThatCode(() -> assertThat(smsService.sendSms("9876543210", "hi")).isEmpty())
                .doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void gatewayErrorAndTimeoutAreLoggedNotThrown() {
        server.expect(requestTo(URL)).andRespond(withServerError());
        assertThat(smsService.sendSms("9876543210", "hi")).isEmpty();

        server.reset();
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("read timed out")));
        assertThat(smsService.sendSms("9876543210", "hi")).isEmpty();
    }

    @Test
    void nothingIsSentWithoutCredentialsOrWithBadInput() {
        SmsService unconfigured = service(new SmsGateProperties(URL, "", "", Duration.ofSeconds(5), Duration.ofSeconds(15), 1));
        assertThat(unconfigured.sendSms("9876543210", "hi")).isEmpty();
        server.verify();   // no HTTP call expected or made

        assertThat(smsService.sendSms("12345", "hi")).isEmpty();
        assertThat(smsService.sendSms("9876543210", "  ")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "9876543210,        +919876543210",
            "'98765 43210',     +919876543210",
            "09876543210,       +919876543210",
            "919876543210,      +919876543210",
            "+91 98765-43210,   +919876543210",
            "+14155550123,      +14155550123",
    })
    void formatsToE164(String input, String expected) {
        assertThat(SmsService.formatPhoneNumber(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345", "+12", "abcdefghij", "5876543210"})
    void rejectsInvalidNumbers(String input) {
        assertThatThrownBy(() -> SmsService.formatPhoneNumber(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anotherSimCanBeChosenButNotZero() {
        SmsService sim2 = service(new SmsGateProperties(URL, "gate-user", "gate-pass", Duration.ofSeconds(5), Duration.ofSeconds(15), 2));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.simNumber").value(2))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"x\",\"state\":\"Pending\"}"));

        assertThat(sim2.sendSms("9876543210", "hello")).isPresent();
        server.verify();

        assertThatThrownBy(() -> new SmsGateProperties(URL, "u", "p", null, null, 0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void passwordIsNotPrintedByToString() {
        assertThat(new SmsGateProperties(URL, "u", "secret-pass", null, null, 1).toString()).doesNotContain("secret-pass");
    }

    @Test
    void sendOrThrowFailsLoudlyWhenGatewayRefuses() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> smsService.sendOrThrow("+919876543210", "123456 is your code"))
                .isInstanceOf(IllegalStateException.class);
    }
}
