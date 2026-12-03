package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ForgotPasswordRequestDTO {
    /** Email or mobile number. */
    private String login;

    /** Older clients send the email here; still accepted. */
    private String email;

    public String loginId() {
        return login != null ? login : email;
    }
}
