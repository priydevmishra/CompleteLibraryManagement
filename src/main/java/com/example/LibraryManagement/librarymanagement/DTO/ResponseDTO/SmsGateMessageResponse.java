package com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * What SMSGate answers when it accepts a message. "state" starts as Pending: the phone sends it a
 * moment later (then Processed / Sent / Delivered, or Failed), so "accepted" is not yet "delivered".
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SmsGateMessageResponse(String id, String state, List<Recipient> recipients) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Recipient(String phoneNumber, String state, String error) {
    }
}
