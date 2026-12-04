package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import java.util.List;

/**
 * Body of POST https://api.sms-gate.app/3rdparty/v1/message
 *   { "textMessage": { "text": "..." }, "phoneNumbers": ["+919876543210"], "simNumber": 1 }
 *
 * simNumber picks the phone's SIM card, counted from 1 (1 = SIM 1). If it is left out, the SMSGate app's
 * own setting decides (OS default, round robin or random), so we always send it.
 */
public record SmsGateMessageRequest(TextMessage textMessage, List<String> phoneNumbers, int simNumber) {

    public record TextMessage(String text) {
    }

    public static SmsGateMessageRequest of(String phoneNumber, String text, int simNumber) {
        return new SmsGateMessageRequest(new TextMessage(text), List.of(phoneNumber), simNumber);
    }
}
