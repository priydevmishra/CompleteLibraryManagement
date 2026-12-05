package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// body of POST /api/v1/issues (librarian only): { "userId": "<student id>", "bookId": 12 }
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IssueBookRequestDTO {
    private UUID userId;
    private Long bookId;
}
