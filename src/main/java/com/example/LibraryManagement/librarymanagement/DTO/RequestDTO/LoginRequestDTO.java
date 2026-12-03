package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequestDTO {
    /** Email or mobile number. */
    private String login;

    /** Older clients send the email here; still accepted. */
    private String email;

    private String password;

    public String loginId() {
        return login != null ? login : email;
    }
}
