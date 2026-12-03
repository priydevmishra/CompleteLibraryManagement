package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

// body of POST /api/v1/users/registrations (librarian creates a student)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StudentRegistrationRequestDTO {
    private String name;
    private String email;
    private String mobileNumber;
    /** Optional, yyyy-MM-dd: the day the student joined (their monthly fee falls due on this day). Default: today. */
    private LocalDate joinedOn;

    public StudentRegistrationRequestDTO(String name, String email, String mobileNumber) {
        this(name, email, mobileNumber, null);
    }
}
