package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// body of POST /api/v1/notifications (admin)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SendNotificationRequestDTO {
    private String email;
    private String title;
    private String message;
    private String type;
}
