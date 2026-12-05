package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// body of POST /api/v1/users/registrations/{id}/verify : the code the student received by SMS
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class VerifyRegistrationRequestDTO {
    private String otp;
}
