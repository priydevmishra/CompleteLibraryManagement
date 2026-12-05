package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ResetPasswordRequestDTO {
    /** Email or mobile number (the same one used to ask for the code). */
    private String login;

    /** Older clients send the email here; still accepted. */
    private String email;
    private String otp;
    private String newPassword;

    public String loginId() {
        return login != null ? login : email;
    }
}
