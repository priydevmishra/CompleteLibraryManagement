package com.example.LibraryManagement.librarymanagement.Entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Set;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "book")
public class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String bookCoverPhoto;
    private String title;
    private String authorName;
    private String isbn;
    private int quantity;
    private Boolean available;
    private int borrowCount;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // No cascade: deleting a book must never silently erase borrowing / fine history.
    @OneToMany(mappedBy = "book")
    private Set<IssueRecord> issueRecords;

    @ManyToOne
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
