package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// body of POST /api/v1/users/registrations (librarian creates a student)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StudentRegistrationRequestDTO {
    private String name;
    private String email;
    private String mobileNumber;
}
