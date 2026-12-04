package com.example.LibraryManagement.librarymanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Android SMS Gateway (SMSGate) Cloud API settings, bound from smsgate.api.*
 *
 *   smsgate.api.url       full "send message" endpoint
 *   smsgate.api.username  from the SMSGate app (Cloud server -> Username), env SMSGATE_USERNAME
 *   smsgate.api.password  from the SMSGate app (Cloud server -> Password), env SMSGATE_PASSWORD
 *   smsgate.api.sim-number which SIM card of the phone sends the SMS, counted from 1 (default 1 = SIM 1),
 *                          env SMSGATE_SIM_NUMBER
 */
@ConfigurationProperties(prefix = "smsgate.api")
public record SmsGateProperties(
        @DefaultValue("https://api.sms-gate.app/3rdparty/v1/message") String url,
        String username,
        String password,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("15s") Duration readTimeout,
        @DefaultValue("1") int simNumber) {

    public SmsGateProperties {
        if (simNumber < 1) {
            throw new IllegalStateException("smsgate.api.sim-number (SMSGATE_SIM_NUMBER) must be 1 or more: 1 = SIM 1, 2 = SIM 2");
        }
    }

    public boolean isConfigured() {
        return username != null && !username.isBlank() && password != null && !password.isBlank();
    }

    // never print the password (records generate toString() with every field)
    @Override
    public String toString() {
        return "SmsGateProperties[url=" + url + ", username=" + username + ", password=***, simNumber=" + simNumber + "]";
    }
}
