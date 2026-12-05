package com.example.LibraryManagement.librarymanagement.Controller;

import com.example.LibraryManagement.librarymanagement.DTO.RequestDTO.RegisterRequestDTO;
import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.RegisterResponseDTO;
import com.example.LibraryManagement.librarymanagement.Service.AuthenticationService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

// The very first admin is inserted with an SQL script; after that an admin creates other admins here.
// Login is the same for everyone: POST /api/v1/auth/login
@RestController
@RequestMapping("/api/v1/admins")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private ObjectMapper objectMapper;

    // multipart: part "data" = JSON { name, email, password }, part "avatar" = image (optional)
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RegisterResponseDTO> createAdmin(
            @RequestPart("data") String data,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar) throws JsonProcessingException {
        RegisterRequestDTO dto = objectMapper.readValue(data, RegisterRequestDTO.class);
        return ResponseEntity.status(HttpStatus.CREATED).body(authenticationService.registerAdminUser(dto, avatar));
    }
}
