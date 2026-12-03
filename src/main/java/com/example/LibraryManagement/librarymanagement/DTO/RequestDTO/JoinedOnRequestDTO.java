package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

// body of PUT /api/v1/users/{id}/membership/joined-on
@Data
@NoArgsConstructor
@AllArgsConstructor
public class JoinedOnRequestDTO {
    /** yyyy-MM-dd. The student's fee cycle starts on this day every month. */
    private LocalDate joinedOn;
}
