package com.example.LibraryManagement.librarymanagement.Entity;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "users")
public class User implements UserDetails {

    // UUID primary key (stored as BINARY(16) in MySQL; read it with BIN_TO_UUID(id))
    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    private String name;
    private String avatar;

    @Column(nullable = false, unique = true)
    private String email;

    // stored as +91XXXXXXXXXX; unique so one phone = one account (MySQL allows many NULLs)
    @Column(unique = true, length = 15)
    private String mobileNumber;

    // true once the student's phone was verified with an OTP when the librarian created the account
    private boolean mobileVerified = false;

    // true for accounts created by someone else (librarian / bootstrap): the user must set
    // their own password before they can use anything else
    private boolean mustChangePassword = false;

    private String password;

    // when the account was created (null for accounts made before this column existed)
    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    // first day of the student's own monthly fee cycle: joined 17 Jul -> pays for 17 Jul-16 Aug, then 17 Aug-16 Sep...
    // Set by the librarian at registration (default: that day). null = use the day the account was created.
    private LocalDate joinedOn;
    private boolean locked = false;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role")
    private Set<String> roles;

    // No cascade: deleting a user must not erase borrowing / fine history. Block the user instead.
    @OneToMany(mappedBy = "user")
    private Set<IssueRecord> issueRecords;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<Notification> notifications;

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return roles.stream()
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toList());
    }

    @Override
    public String getPassword(){
        return password;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return !locked;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
