package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// body of POST /api/v1/issues
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IssueBookRequestDTO {
    private Long bookId;
}
