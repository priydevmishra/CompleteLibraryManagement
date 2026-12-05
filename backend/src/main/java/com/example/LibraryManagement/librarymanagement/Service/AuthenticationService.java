package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.RegisterResponseDTO;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.LoginRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.RegisterRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.LoginResponseDTO;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import com.example.LibraryManagement.librarymanagement.util.LoginId;
import com.example.LibraryManagement.librarymanagement.util.PasswordPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashSet;
import java.util.Set;

@Service
public class AuthenticationService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StorageService storageService;

    @Autowired
    private PasswordEncoder passwordEncoder;  // spring gives these two Classes by default

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private JWTService jwtService;

    // Students no longer sign up themselves: the librarian creates them
    // (see StudentRegistrationService, POST /api/v1/users/registrations).

    public RegisterResponseDTO registerAdminUser(RegisterRequestDTO registerRequestDTO, MultipartFile avatar){

        PasswordPolicy.check(registerRequestDTO.getPassword(), registerRequestDTO.getEmail());

        if(userRepository.getUserByEmail(registerRequestDTO.getEmail()).isPresent()){
            throw new ConflictException("User already Exist");
        }

        Set<String> roles = new HashSet<>();
        roles.add("ROLE_ADMIN");
        roles.add("ROLE_USER");

        User user = new User();
        user.setName(registerRequestDTO.getName());
        user.setEmail(registerRequestDTO.getEmail());
        user.setPassword(passwordEncoder.encode(registerRequestDTO.getPassword()));
        user.setRoles(roles);
        user.setMustChangePassword(true);   // created by another admin -> set own password at first login
        User savedAdmin = userRepository.save(user);

        if (avatar != null && !avatar.isEmpty()) {
            savedAdmin.setAvatar(storageService.uploadAvatar(avatar, savedAdmin.getId()));
            userRepository.save(savedAdmin);
        }

        return new RegisterResponseDTO("Admin successfully Registered with email "+savedAdmin.getEmail(),savedAdmin.getId(),savedAdmin.getEmail());
    }

    // Students can log in with their email or their verified mobile number.
    public LoginResponseDTO login(LoginRequestDTO loginRequestDTO){
        String loginId = loginRequestDTO.loginId() == null ? "" : loginRequestDTO.loginId().trim();

        // Spring Security knows users by email. A mobile number is turned into the account's email first.
        // An id that matches nobody is passed on unchanged, so it fails inside Spring Security exactly like
        // a wrong password: same 401 message, and the same password-hashing time (no way to probe numbers).
        String email = LoginId.find(userRepository, loginId).map(User::getEmail).orElse(loginId);

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, loginRequestDTO.getPassword())
        );

        User user = userRepository.getUserByEmail(email).orElseThrow(() -> new BadCredentialsException("Bad credentials"));

        String jwtToken = jwtService.generateToken(user.getEmail());
        return LoginResponseDTO.builder()
                .jwtToken(jwtToken)
                .email(user.getEmail())
                .roles(user.getRoles())
                .mustChangePassword(user.isMustChangePassword())
                .message(user.isMustChangePassword()
                        ? "Logged in. Please set your own password to continue."
                        : "You are Successfully Logged In")
                .build();
    }
}
