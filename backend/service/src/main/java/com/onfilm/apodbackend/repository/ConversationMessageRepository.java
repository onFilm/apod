package com.onfilm.apodbackend.repository;

import com.onfilm.apodbackend.model.ConversationMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link ConversationMessage} entities.
 */
@Repository
public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, UUID> {

    /**
     * Lists all messages in a conversation in chronological order.
     *
     * @param conversationId Conversation ID.
     * @return Messages sorted oldest first.
     */
    List<ConversationMessage> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);
}
