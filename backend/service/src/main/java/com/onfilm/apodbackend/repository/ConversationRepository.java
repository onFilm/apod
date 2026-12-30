package com.onfilm.apodbackend.repository;

import com.onfilm.apodbackend.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Conversation} entities.
 */
@Repository
public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    /**
     * Lists conversations owned by a user, most recently updated first.
     *
     * @param userId Owner user ID.
     * @return User conversations sorted by {@code updatedAt} descending.
     */
    List<Conversation> findByUserIdOrderByUpdatedAtDesc(UUID userId);

    /**
     * Finds a conversation only if owned by the specified user.
     *
     * @param id     Conversation ID.
     * @param userId Owner user ID.
     * @return Matching conversation, if owned by the user.
     */
    Optional<Conversation> findByIdAndUserId(UUID id, UUID userId);
}
