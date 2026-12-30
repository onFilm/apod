package com.onfilm.apodbackend.repository;

import com.onfilm.apodbackend.model.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link UserAccount} persistence.
 */
@Repository
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    /**
     * Finds a user by normalized email address.
     *
     * @param email Lowercase email address.
     * @return Matching user, if present.
     */
    Optional<UserAccount> findByEmail(String email);

    /**
     * Checks whether an email address is already registered.
     *
     * @param email Lowercase email address.
     * @return {@code true} if the email exists.
     */
    boolean existsByEmail(String email);
}
