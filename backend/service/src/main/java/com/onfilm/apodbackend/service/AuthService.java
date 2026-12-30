package com.onfilm.apodbackend.service;

import com.onfilm.apodbackend.model.UserAccount;
import com.onfilm.apodbackend.repository.UserAccountRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Handles user registration, password verification, and account lookup.
 */
@Service
public class AuthService {

    private static final int MIN_PASSWORD_LENGTH = 6;

    private final UserAccountRepository userAccountRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    /**
     * Creates a new {@link AuthService}.
     *
     * @param userAccountRepository Repository for persisted user accounts.
     */
    public AuthService(UserAccountRepository userAccountRepository) {
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = new BCryptPasswordEncoder();
    }

    /**
     * Registers a new user account with a BCrypt-hashed password.
     *
     * @param email    User email address.
     * @param password Plaintext password (minimum 6 characters).
     * @return The saved {@link UserAccount}.
     */
    public UserAccount signup(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isEmpty() || !normalizedEmail.contains("@")) {
            throw new IllegalArgumentException("A valid email address is required.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least 6 characters.");
        }
        if (userAccountRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalStateException("An account with this email already exists.");
        }
        UserAccount user = new UserAccount(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(password),
                Instant.now()
        );
        return userAccountRepository.save(user);
    }

    /**
     * Authenticates a user using email and password.
     *
     * @param email    User email address.
     * @param password Plaintext password.
     * @return The authenticated {@link UserAccount}.
     */
    public UserAccount login(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        UserAccount user = userAccountRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new SecurityException("Invalid email or password."));
        if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new SecurityException("Invalid email or password.");
        }
        return user;
    }

    /**
     * Looks up a user by ID.
     *
     * @param userId User identifier.
     * @return The matching {@link UserAccount}.
     */
    public UserAccount getUser(UUID userId) {
        return userAccountRepository.findById(userId)
                .orElseThrow(() -> new SecurityException("User account not found."));
    }

    /**
     * Normalizes an email address to lowercase and trimmed form.
     *
     * @param email Raw email input.
     * @return Normalized email string.
     */
    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
