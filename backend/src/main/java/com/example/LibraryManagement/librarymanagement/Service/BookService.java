package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.BookDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.UpdateBookQuantityStockDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SavedBookResponseDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.UpdateBookResponseDTO;
import com.example.LibraryManagement.librarymanagement.Entity.Book;
import com.example.LibraryManagement.librarymanagement.Entity.Category;
import com.example.LibraryManagement.librarymanagement.Repository.BookRepository;
import com.example.LibraryManagement.librarymanagement.Repository.CategoryRepository;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import jakarta.annotation.PostConstruct;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class BookService {

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private IssueRecordRepository issueRecordRepository;

    @Autowired
    private ModelMapper mapper;

    @Autowired
    private StorageService storageService;

    // NOTE: methods returning Page<...> are intentionally NOT @Cacheable.
    // Spring's PageImpl cannot be read back from Redis (no default constructor), so a cache hit
    // would throw. Cache only plain DTOs / lists.

    // GET /api/v1/books - list + search + filters in one place (all filters optional)
    @Transactional(readOnly = true)
    public Page<BookDTO> searchBooks(String q, Long categoryId, String author, Boolean available, Pageable pageable){
        return bookRepository.search(Paging.blankToNull(q), categoryId, Paging.blankToNull(author), available, pageable)
                .map(this::convertBookToBookDTO);
    }

    @Cacheable(value = "bookById", key = "#id")
    public BookDTO getBookById(Long id){
        Book searchedBook = bookRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Book","Id",id.toString()));
        return convertBookToBookDTO(searchedBook);
    }

    @Transactional
    @CacheEvict(value = {
            "bookById",
            "similarBooks", "totalBooks", "topCategories"
    }, allEntries = true)
    public SavedBookResponseDTO createBook(BookDTO bookDTO, MultipartFile bookCoverPhoto){

        if (bookDTO == null) {
            throw new BadRequestException("Book details are required");
        }

        Book book = new Book();
        applyDto(bookDTO, book);
        book.setBorrowCount(0);
        Book savedBook = bookRepository.save(book);

        if(bookCoverPhoto != null && !bookCoverPhoto.isEmpty()){
            String url = storageService.uploadCoverPhoto(bookCoverPhoto, savedBook.getId());
            savedBook.setBookCoverPhoto(url);
            bookRepository.save(savedBook);
        }
        return new SavedBookResponseDTO(
                "Book successfully saved with name : " + savedBook.getTitle(),
                savedBook.getTitle(),
                savedBook.getAuthorName(),
                true
        );
    }

    @Transactional
    @CacheEvict(value = {
            "bookById",
            "similarBooks", "totalBooks", "topCategories"
    }, allEntries = true)
    public SavedBookResponseDTO updateBook(Long id, BookDTO bookDTO, MultipartFile bookCoverPhoto){
        if (bookDTO == null) {
            throw new BadRequestException("Book details are required");
        }

        Book oldBook = bookRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Book","Id",id.toString()));

        applyDto(bookDTO, oldBook);

        if(bookCoverPhoto != null && !bookCoverPhoto.isEmpty()){
            String previousPhoto = oldBook.getBookCoverPhoto();
            String url = storageService.uploadCoverPhoto(bookCoverPhoto, oldBook.getId());
            oldBook.setBookCoverPhoto(url);
            storageService.deletePhoto(previousPhoto); // don't leave the old image orphaned in S3
        }

        Book savedBook = bookRepository.save(oldBook);

        return new SavedBookResponseDTO(
                "Book successfully updated with name : " + savedBook.getTitle(),
                savedBook.getTitle(),
                savedBook.getAuthorName(),
                true
        );
    }

    @Transactional
    @CacheEvict(value = {
            "bookById",
            "similarBooks", "totalBooks", "topCategories"
    }, allEntries = true)
    public SavedBookResponseDTO deleteBook(Long id){
        Book book = bookRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Book","Id",id.toString()));

        // Keep the borrowing / fine history intact. Set the stock to 0 instead to retire a book.
        if (issueRecordRepository.existsByBook_Id(id)) {
            throw new ConflictException("This book has issue history and cannot be deleted. "
                    + "Set its stock to 0 to make it unavailable instead.");
        }

        String coverPhoto = book.getBookCoverPhoto();
        bookRepository.delete(book);
        bookRepository.flush();                 // make sure the DB delete worked before removing the image
        storageService.deletePhoto(coverPhoto);

        return new SavedBookResponseDTO(
                "Book successfully Deleted with name : " + book.getTitle(),
                book.getTitle(),
                book.getAuthorName(),
                true
        );
    }

    @Transactional
    @CacheEvict(value = {
            "bookById",
            "similarBooks", "totalBooks"
    }, allEntries = true)
    public Map<String, Object> deleteCoverPhoto(Long bookId){
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book","Id",bookId.toString()));

        if(book.getBookCoverPhoto() != null){
            storageService.deletePhoto(book.getBookCoverPhoto());
            book.setBookCoverPhoto(null);
            bookRepository.save(book);
            return Map.of("message","The Book Cover Photo is deleted successfully","success",true);
        }

        return Map.of("message","the Book Cover photo was not available","success",true);
    }

    @Transactional
    @CacheEvict(value = {
            "bookById",
            "similarBooks", "totalBooks"
    }, allEntries = true)
    public UpdateBookResponseDTO updateStock(UpdateBookQuantityStockDTO updateBookQuantityStockDTO, Long bookId){

        // lock the row so this can't race with an issue/return of the same book
        Book book = bookRepository.findByIdForUpdate(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book","Id",bookId.toString()));
        int newQuantity = book.getQuantity() + updateBookQuantityStockDTO.getQuantity();

        if(newQuantity < 0){
            throw new BadRequestException("Updated Book quantity cannot be negative.");
        }

        book.setQuantity(newQuantity);
        book.setAvailable(newQuantity > 0); // restocking an out-of-stock book makes it issuable again
        bookRepository.save(book);
        return new UpdateBookResponseDTO(
                "Book Updated successfully, now book " + book.getTitle() + " has quantity " + book.getQuantity(),
                true
        );
    }

    @Cacheable(value = "similarBooks", key = "#bookId")
    public List<BookDTO> getSimilarBooks(Long bookId) {

        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book", "Id", bookId.toString()));

        List<Book> similarBooks = new ArrayList<>();

        if (book.getAuthorName() != null) {
            similarBooks.addAll(bookRepository.findByAuthorName(book.getAuthorName()));
        }

        if (book.getCategory() != null) {
            similarBooks.addAll(bookRepository.findByCategory_Id(book.getCategory().getId()));
        }

        // Collectors.toList() (ArrayList), not .toList(): the immutable list from .toList()
        // cannot be deserialized back from the Redis cache.
        return similarBooks.stream()
                .filter(b -> !b.getId().equals(book.getId()))
                .collect(Collectors.toMap(Book::getId, b -> b, (a, b) -> a))
                .values()
                .stream()
                .sorted(Comparator.comparing(Book::getBorrowCount).reversed())
                .map(this::convertBookToBookDTO)
                .collect(Collectors.toList());
    }

    // most borrowed first
    @Transactional(readOnly = true)
    public Page<BookDTO> trendingBooks(int page, int size){
        return bookRepository.findAll(Paging.of(page, size, Sort.by("borrowCount").descending()))
                .map(this::convertBookToBookDTO);
    }

    @Transactional(readOnly = true)
    public Page<BookDTO> getLowStock(int threshold, Pageable pageable){
        return bookRepository.findByQuantityLessThanEqual(threshold, pageable).map(this::convertBookToBookDTO);
    }

    // newest first
    @Transactional(readOnly = true)
    public Page<BookDTO> recentlyAddedBooks(int page, int size){
        return bookRepository.findAll(Paging.of(page, size, Sort.by("createdAt").descending()))
                .map(this::convertBookToBookDTO);
    }

    @Cacheable(value = "totalBooks")
    public long countTotalBooks(){
        return bookRepository.count();
    }

    @PostConstruct
    public void setupMapper() {
        mapper.typeMap(Book.class, BookDTO.class)
                .addMappings(m -> {
                    m.map(src -> src.getCategory().getName(), BookDTO::setCategory);
                    m.map(src -> src.getCategory().getId(), BookDTO::setCategoryId);
                });
    }

    // The cover is stored as a plain S3 URL; the bucket is private, so hand out a signed link.
    private BookDTO convertBookToBookDTO(Book book) {
        BookDTO dto = mapper.map(book, BookDTO.class);
        dto.setBookCoverPhoto(storageService.signedUrl(dto.getBookCoverPhoto()));
        return dto;
    }

    // Copies the editable fields from the request. id, createdAt and borrowCount are never taken from the client.
    private void applyDto(BookDTO dto, Book book) {
        if (dto.getTitle() == null || dto.getTitle().isBlank()) {
            throw new BadRequestException("Book title is required");
        }
        if (dto.getQuantity() < 0) {
            throw new BadRequestException("Book quantity cannot be negative");
        }

        book.setTitle(dto.getTitle().trim());
        book.setAuthorName(dto.getAuthorName());
        book.setIsbn(dto.getIsbn());
        book.setQuantity(dto.getQuantity());
        // a book can be switched off manually, but never "available" with zero copies
        book.setAvailable(dto.getQuantity() > 0 && !Boolean.FALSE.equals(dto.getAvailable()));
        book.setCategory(resolveCategory(dto));
    }

    private Category resolveCategory(BookDTO dto) {
        if (dto.getCategoryId() != null) {
            return categoryRepository.findById(dto.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category", "Id", dto.getCategoryId().toString()));
        }
        if (dto.getCategory() != null && !dto.getCategory().isBlank()) {
            return categoryRepository.findFirstByNameIgnoreCase(dto.getCategory().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Category", "name", dto.getCategory()));
        }
        throw new BadRequestException("categoryId (or category name) is required");
    }
}
