package com.onfilm.apodbackend.service;

import com.onfilm.apodbackend.model.UserAccount;
import com.onfilm.apodbackend.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AuthService}.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserAccountRepository userAccountRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userAccountRepository);
    }

    /**
     * Tests successful signup and login with BCrypt hashing.
     */
    @Test
    void signupAndLogin_withValidCredentials_shouldSucceed() {
        when(userAccountRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        UserAccount created = authService.signup("  Alice@Example.com ", "secret123");
        assertEquals("alice@example.com", created.getEmail());

        when(userAccountRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(created));
        UserAccount loggedIn = authService.login("alice@example.com", "secret123");
        assertEquals(created.getId(), loggedIn.getId());

        when(userAccountRepository.findById(created.getId())).thenReturn(Optional.of(created));
        assertEquals(created.getId(), authService.getUser(created.getId()).getId());
    }

    /**
     * Tests signup validation branches and duplicate email conflict.
     */
    @Test
    void signup_withInvalidOrDuplicateInput_shouldThrow() {
        assertThrows(IllegalArgumentException.class, () -> authService.signup(null, "secret123"));
        assertThrows(IllegalArgumentException.class, () -> authService.signup("bad-email", "secret123"));
        assertThrows(IllegalArgumentException.class, () -> authService.signup("a@b.com", null));
        assertThrows(IllegalArgumentException.class, () -> authService.signup("a@b.com", "123"));

        when(userAccountRepository.existsByEmail("dup@example.com")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> authService.signup("dup@example.com", "secret123"));
    }

    /**
     * Tests login failure branches and missing user lookup.
     */
    @Test
    void loginAndGetUser_whenInvalid_shouldThrowSecurityException() {
        when(userAccountRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        assertThrows(SecurityException.class, () -> authService.login("missing@example.com", "secret123"));

        when(userAccountRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(inv -> inv.getArgument(0));
        UserAccount bob = authService.signup("bob@example.com", "secret123");
        when(userAccountRepository.findByEmail("bob@example.com")).thenReturn(Optional.of(bob));

        assertThrows(SecurityException.class, () -> authService.login("bob@example.com", null));
        assertThrows(SecurityException.class, () -> authService.login("bob@example.com", "wrongpass"));

        UUID randomId = UUID.randomUUID();
        when(userAccountRepository.findById(randomId)).thenReturn(Optional.empty());
        assertThrows(SecurityException.class, () -> authService.getUser(randomId));
    }
}
