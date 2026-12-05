package com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IssueRecordResponseDTO {
    private Long issueRecordId;  // Correct
    private String title;        // Book title
    private String authorName;
    private String isbn;
    private LocalDate issueDate;
    private LocalDate dueDate;
    private LocalDate returnDate;
    private Boolean isReturn;
    private Long fine;
    private boolean paidFine;          // true once an admin recorded the cash payment
    private LocalDateTime finePaidAt;
    private String studentName;
}
