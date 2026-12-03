package com.example.LibraryManagement.librarymanagement.DTO;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
public class MessageResponse {

    private Long issueRecordId;
    private String message;
    private int status;
    private LocalDateTime dateTime;
    private boolean success;

    // For API responses without recordId
    public MessageResponse(String message, int status, LocalDateTime dateTime, boolean success) {
        this.message = message;
        this.status = status;
        this.dateTime = dateTime;
        this.success = success;
    }

    // For API responses WITH recordId
    public MessageResponse(Long issueRecordId, String message, int status, LocalDateTime dateTime, boolean success) {
        this.issueRecordId = issueRecordId;
        this.message = message;
        this.status = status;
        this.dateTime = dateTime;
        this.success = success;
    }
}
