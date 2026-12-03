package com.example.LibraryManagement.librarymanagement.DTO;

import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserDTO {

    private UUID id;

    private String name;

    private String avatar;

    private String email;

    private String mobileNumber;

    private Set<String> roles;
}

