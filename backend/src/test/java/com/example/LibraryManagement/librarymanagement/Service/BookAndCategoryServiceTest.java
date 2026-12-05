package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.BookDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.UpdateBookQuantityStockDTO;
import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.Category;
import com.example.LibraryManagement.librarymanagement.Repository.BookRepository;
import com.example.LibraryManagement.librarymanagement.Repository.CategoryRepository;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BookAndCategoryServiceTest {

    // ------------------------------------------------------------------
    @Nested
    @ExtendWith(MockitoExtension.class)
    class Books {

        @Mock private BookRepository bookRepository;
        @Mock private CategoryRepository categoryRepository;
        @Mock private IssueRecordRepository issueRecordRepository;
        @Mock private StorageService storageService;

        @Spy private ModelMapper mapper = new ModelMapper();

        @InjectMocks private BookService bookService;

        // The bucket is private: the API must hand out a signed link, not the stored plain URL.
        @Test
        void bookResponseCarriesASignedCoverLink() {
            Book book = book(10L, 1, true);
            book.setCategory(category(4L, "Fiction"));
            book.setBookCoverPhoto("https://b.s3.amazonaws.com/books/10.jpg");
            when(bookRepository.findById(10L)).thenReturn(Optional.of(book));
            when(storageService.signedUrl("https://b.s3.amazonaws.com/books/10.jpg"))
                    .thenReturn("https://b.s3.amazonaws.com/books/10.jpg?X-Amz-Signature=abc");

            assertThat(bookService.getBookById(10L).getBookCoverPhoto())
                    .isEqualTo("https://b.s3.amazonaws.com/books/10.jpg?X-Amz-Signature=abc");
            assertThat(book.getBookCoverPhoto()).isEqualTo("https://b.s3.amazonaws.com/books/10.jpg"); // entity untouched
        }

        @Test
        void createBookLinksTheCategoryById() {
            Category fiction = category(4L, "Fiction");
            when(categoryRepository.findById(4L)).thenReturn(Optional.of(fiction));
            when(bookRepository.save(any(Book.class))).thenAnswer(inv -> inv.getArgument(0));

            bookService.createBook(dto("Dune", 3, 4L, null), null);

            Book saved = captureSavedBook();
            assertThat(saved.getCategory()).isSameAs(fiction);
            assertThat(saved.getAvailable()).isTrue();
            assertThat(saved.getBorrowCount()).isZero();
        }

        @Test
        void createBookStillAcceptsTheCategoryName() {
            Category fiction = category(4L, "Fiction");
            when(categoryRepository.findFirstByNameIgnoreCase("fiction")).thenReturn(Optional.of(fiction));
            when(bookRepository.save(any(Book.class))).thenAnswer(inv -> inv.getArgument(0));

            bookService.createBook(dto("Dune", 3, null, "fiction"), null);

            assertThat(captureSavedBook().getCategory()).isSameAs(fiction);
        }

        @Test
        void createBookWithoutCategoryIsRejected() {
            assertThatThrownBy(() -> bookService.createBook(dto("Dune", 3, null, null), null))
                    .isInstanceOf(BadRequestException.class);
            verify(bookRepository, never()).save(any());
        }

        @Test
        void createBookWithUnknownCategoryIs404() {
            when(categoryRepository.findById(77L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> bookService.createBook(dto("Dune", 3, 77L, null), null))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void bookWithZeroCopiesIsNeverAvailable() {
            when(categoryRepository.findById(4L)).thenReturn(Optional.of(category(4L, "Fiction")));
            when(bookRepository.save(any(Book.class))).thenAnswer(inv -> inv.getArgument(0));
            BookDTO request = dto("Dune", 0, 4L, null);
            request.setAvailable(true);

            bookService.createBook(request, null);

            assertThat(captureSavedBook().getAvailable()).isFalse();
        }

        @Test
        void restockingMakesTheBookAvailableAgain() {
            Book book = book(10L, 0, false);
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book));

            bookService.updateStock(new UpdateBookQuantityStockDTO(5), 10L);

            assertThat(book.getQuantity()).isEqualTo(5);
            assertThat(book.getAvailable()).isTrue();
        }

        @Test
        void stockCannotGoNegative() {
            when(bookRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(book(10L, 2, true)));
            assertThatThrownBy(() -> bookService.updateStock(new UpdateBookQuantityStockDTO(-3), 10L))
                    .isInstanceOf(BadRequestException.class);
        }

        @Test
        void bookWithIssueHistoryCannotBeDeleted() {
            Book book = book(10L, 1, true);
            book.setBookCoverPhoto("https://b.s3.amazonaws.com/books/10.jpg");
            when(bookRepository.findById(10L)).thenReturn(Optional.of(book));
            when(issueRecordRepository.existsByBook_Id(10L)).thenReturn(true);

            assertThatThrownBy(() -> bookService.deleteBook(10L)).isInstanceOf(ConflictException.class);
            verify(bookRepository, never()).delete(any());
            verifyNoInteractions(storageService);   // photo kept too
        }

        @Test
        void bookWithoutHistoryIsDeletedBeforeItsPhoto() {
            Book book = book(10L, 1, true);
            book.setBookCoverPhoto("https://b.s3.amazonaws.com/books/10.jpg");
            when(bookRepository.findById(10L)).thenReturn(Optional.of(book));
            when(issueRecordRepository.existsByBook_Id(10L)).thenReturn(false);

            bookService.deleteBook(10L);

            InOrder order = inOrder(bookRepository, storageService);
            order.verify(bookRepository).delete(book);
            order.verify(bookRepository).flush();
            order.verify(storageService).deletePhoto("https://b.s3.amazonaws.com/books/10.jpg");
        }

        private Book captureSavedBook() {
            ArgumentCaptor<Book> captor = ArgumentCaptor.forClass(Book.class);
            verify(bookRepository, atLeastOnce()).save(captor.capture());
            return captor.getValue();
        }
    }

    // ------------------------------------------------------------------
    @Nested
    @ExtendWith(MockitoExtension.class)
    class Categories {

        @Mock private CategoryRepository categoryRepository;
        @Mock private BookRepository bookRepository;
        @Mock private StorageService storageService;

        @Spy private ModelMapper mapper = new ModelMapper();

        @InjectMocks private CategoryService categoryService;

        @Test
        void categoryResponseCarriesASignedPhotoLink() {
            Category fiction = category(4L, "Fiction");
            fiction.setCategoryPhoto("https://b.s3.amazonaws.com/categories/4.jpg");
            when(categoryRepository.findById(4L)).thenReturn(Optional.of(fiction));
            when(storageService.signedUrl("https://b.s3.amazonaws.com/categories/4.jpg"))
                    .thenReturn("https://b.s3.amazonaws.com/categories/4.jpg?X-Amz-Signature=abc");

            assertThat(categoryService.getCategoryById(4L).getCategoryPhoto())
                    .isEqualTo("https://b.s3.amazonaws.com/categories/4.jpg?X-Amz-Signature=abc");
        }

        // Before the fix this deleted every book in the category and all their issue records.
        @Test
        void categoryWithBooksCannotBeDeleted() {
            when(categoryRepository.findById(4L)).thenReturn(Optional.of(category(4L, "Fiction")));
            when(bookRepository.countByCategory_Id(4L)).thenReturn(12L);

            assertThatThrownBy(() -> categoryService.deleteCategory(4L))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("12 book(s)");
            verify(categoryRepository, never()).delete(any());
        }

        @Test
        void emptyCategoryIsDeleted() {
            Category empty = category(5L, "Empty");
            when(categoryRepository.findById(5L)).thenReturn(Optional.of(empty));
            when(bookRepository.countByCategory_Id(5L)).thenReturn(0L);

            categoryService.deleteCategory(5L);

            verify(categoryRepository).delete(empty);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static BookDTO dto(String title, int quantity, Long categoryId, String categoryName) {
        BookDTO dto = new BookDTO();
        dto.setTitle(title);
        dto.setAuthorName("Frank Herbert");
        dto.setQuantity(quantity);
        dto.setCategoryId(categoryId);
        dto.setCategory(categoryName);
        return dto;
    }

    private static Book book(Long id, int quantity, boolean available) {
        Book b = new Book();
        b.setId(id);
        b.setTitle("Dune");
        b.setQuantity(quantity);
        b.setAvailable(available);
        return b;
    }

    private static Category category(Long id, String name) {
        Category c = new Category();
        c.setId(id);
        c.setName(name);
        return c;
    }
}
