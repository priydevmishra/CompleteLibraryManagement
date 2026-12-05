package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.ChangePasswordRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.UserDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.util.Paging;
import com.example.LibraryManagement.librarymanagement.util.PasswordPolicy;
import org.springframework.transaction.annotation.Transactional;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class UserService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ModelMapper modelMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    private StorageService storageService;

    @Autowired
    private IssueRecordRepository issueRecordRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private FineService fineService;


    // student
    @Cacheable(
            value = "userProfile",
            key = "T(org.springframework.security.core.context.SecurityContextHolder).getContext().authentication.name"
    )
    public UserDTO viewProfile(){
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User","Email",email));
        return toDto(user);
    }


    // student
    @CacheEvict(value = {"userProfile","userById","userList","searchUser"}, allEntries = true)
    public UserDTO updateProfile(UserDTO userDTO, MultipartFile avatar){
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User existing = userRepository.getUserByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User","Email",email));
        if (userDTO.getName() != null && !userDTO.getName().isBlank()) {
            existing.setName(userDTO.getName().trim());
        }
        // The mobile number was verified by OTP when the librarian created the account and it must stay
        // unique, so students cannot change it here (and email is the login). Ask the librarian instead.
        if (avatar != null && !avatar.isEmpty()) {
            String previousAvatar = existing.getAvatar();
            String avatarUrl = storageService.uploadAvatar(avatar, existing.getId());
            existing.setAvatar(avatarUrl);
            storageService.deletePhoto(previousAvatar);
        }
        User us = userRepository.save(existing);
        return toDto(us);
    }


    // student
    @CacheEvict(value = {"userProfile","userById","userList","searchUser"}, allEntries = true)
    public void changePassword(ChangePasswordRequestDTO changePasswordRequestDTO){

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User","Email",email));

        if(changePasswordRequestDTO.getOldPassword() == null
                || !passwordEncoder.matches(changePasswordRequestDTO.getOldPassword(), user.getPassword())){
            // 400, not 401: a 401 would make the frontend think the user was logged out
            throw new BadRequestException("Old password is incorrect");
        }

        PasswordPolicy.check(changePasswordRequestDTO.getNewPassword(), user.getEmail());

        if(passwordEncoder.matches(changePasswordRequestDTO.getNewPassword(), user.getPassword())){
            throw new IllegalStateException("New Password cannot be same as Old Password");
        }

        user.setPassword(passwordEncoder.encode(changePasswordRequestDTO.getNewPassword()));
        user.setMustChangePassword(false);   // first-login temporary password replaced -> full access
        userRepository.save(user);
    }


    // The user's own issued books / history now come from GET /api/v1/issues/me?status=active|returned

    private User currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.getUserByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User","Email",email));
    }

    private boolean isReturned(IssueRecord record) {
        return Boolean.TRUE.equals(record.getIsReturn());
    }

    private boolean isOverdue(IssueRecord record) {
        return !isReturned(record) && record.getDueDate() != null && record.getDueDate().isBefore(LocalDate.now());
    }

    // student - total fine still owed (unpaid fines of returned books + fines growing on overdue books)
    @Transactional(readOnly = true)
    public long getOutstandingFine() {
        return fineService.outstandingFine(currentUser());
    }


    // student
    @Transactional(readOnly = true)
    public Map<String, Object> userDashboard(){

        User user = currentUser();

        long totalBooks = user.getIssueRecords().size();                                   // ever issued
        long booksOverdue = user.getIssueRecords().stream().filter(this::isOverdue).count(); // still out & past due
        long totalFine = fineService.outstandingFine(user);
        long totalReturnedBooks = user.getIssueRecords().stream().filter(this::isReturned).count();

        return Map.of("totalBooks",totalBooks, "booksOverdue",booksOverdue,"totalFine",totalFine,"totalReturnedBooks",totalReturnedBooks);
    }


    // admin - GET /api/v1/users?q=  (q optional: part of the name; replaces /users/search)
    @Transactional(readOnly = true)
    public Page<UserDTO> getAllUsers(String q, Pageable pageable){
        String name = Paging.blankToNull(q);
        Page<User> users = (name == null)
                ? userRepository.findAll(pageable)
                : userRepository.search(name, mobileDigits(name), pageable);
        return users.map(user -> toDto(user));
    }


    // admin
    @Cacheable(value = "userById", key = "#userId")
    public UserDTO getUserById(UUID userId){
        User user = userRepository.findById(userId).orElseThrow(()-> new ResourceNotFoundException("User","Id",userId.toString()));
        return toDto(user);
    }


    // admin
    @CacheEvict(value = {"userById","userList","searchUser"}, allEntries = true)
    @Transactional
    public Map<String, Object> deleteUser(UUID userId){
        User user = userRepository.findById(userId).orElseThrow(()-> new ResourceNotFoundException("User","Id",userId.toString()));

        // Keep borrowing / fine history. Use block instead for users who have borrowed books.
        if (issueRecordRepository.existsByUser_Id(userId)) {
            throw new ConflictException("This user has issue history and cannot be deleted. Block the user instead.");
        }

        String avatar = user.getAvatar();
        userRepository.delete(user);
        userRepository.flush();
        storageService.deletePhoto(avatar);
        return Map.of("message","user successfully deleted with userId "+user.getId(),"success",true);
    }


    // admin
    @CacheEvict(value = {"userById","userList","searchUser"}, allEntries = true)
    public Map<String, Object> blockUser(UUID userId){
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User","Id",userId.toString()));
        user.setLocked(true);
        userRepository.save(user);
        return Map.of("message","User successfully blocked with id "+userId, "success",true);
    }

    // admin
    @CacheEvict(value = {"userById","userList","searchUser"}, allEntries = true)
    public Map<String, Object> unblockUser(UUID userId){
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User","Id",userId.toString()));
        user.setLocked(false);
        userRepository.save(user);
        return Map.of("message","User successfully unblocked with id "+userId, "success",true);
    }


    // admin
    @CacheEvict(value = {"userProfile","userById","userList","searchUser"}, allEntries = true)
    public void removeUserAvatar(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId.toString()));

        if (user.getAvatar() == null || user.getAvatar().isEmpty()) {
            return;
        }

        storageService.deletePhoto(user.getAvatar());
        user.setAvatar(null);
        userRepository.save(user);
    }


    // admin
    @CacheEvict(value = {"userProfile","userById","userList","searchUser"}, allEntries = true)
    public void updateAvatar(UUID userId, MultipartFile avatar) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId.toString()));

        if (avatar == null || avatar.isEmpty()) {
            throw new BadRequestException("Avatar file is empty");
        }

        if (user.getAvatar() != null) {
            storageService.deletePhoto(user.getAvatar());
        }

        String url = storageService.uploadAvatar(avatar, userId);
        user.setAvatar(url);

        userRepository.save(user);
    }

    // "98765 43210" or "+91-98765..." -> "9876543210" so it matches the stored +91XXXXXXXXXX. null if not a number.
    static String mobileDigits(String q) {
        String digits = q.replaceAll("[\\s()+-]", "");
        return digits.matches("\\d{3,}") ? digits : null;
    }

    // The avatar is stored as a plain S3 URL; the bucket is private, so hand out a signed link.
    private UserDTO toDto(User user) {
        UserDTO dto = modelMapper.map(user, UserDTO.class);
        dto.setAvatar(storageService.signedUrl(dto.getAvatar()));
        return dto;
    }
}
