package com.example.LibraryManagement.librarymanagement.DTO;

import lombok.*;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BookDTO {
    private long id;
    private String title;
    private String authorName;
    private String bookCoverPhoto;
    private String isbn;
    private int quantity;
    private Boolean available;
    // When creating/updating a book send categoryId (preferred) or the category name.
    // In responses both are filled.
    private Long categoryId;
    private String category;
}
