package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import java.util.List;

/**
 * Body of POST https://api.sms-gate.app/3rdparty/v1/message
 *   { "textMessage": { "text": "..." }, "phoneNumbers": ["+919876543210"] }
 */
public record SmsGateMessageRequest(TextMessage textMessage, List<String> phoneNumbers) {

    public record TextMessage(String text) {
    }

    public static SmsGateMessageRequest of(String phoneNumber, String text) {
        return new SmsGateMessageRequest(new TextMessage(text), List.of(phoneNumber));
    }
}
