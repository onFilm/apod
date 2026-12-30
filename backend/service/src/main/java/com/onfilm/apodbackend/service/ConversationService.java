package com.onfilm.apodbackend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.dto.ConversationDetailDto;
import com.onfilm.apodbackend.dto.ConversationMessageDto;
import com.onfilm.apodbackend.dto.ConversationSummaryDto;
import com.onfilm.apodbackend.model.Conversation;
import com.onfilm.apodbackend.model.ConversationMessage;
import com.onfilm.apodbackend.repository.ConversationMessageRepository;
import com.onfilm.apodbackend.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Manages user-scoped AI chat conversations and messages in PostgreSQL.
 */
@Service
@RequiredArgsConstructor
public class ConversationService {

    static final String DEFAULT_TITLE = "New conversation";
    static final int MAX_TITLE_LENGTH = 160;

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final ObjectMapper objectMapper;

    /**
     * Lists all conversations belonging to a user, newest updated first.
     *
     * @param userId Owner user ID.
     * @return Conversation summaries.
     */
    public List<ConversationSummaryDto> list(UUID userId) {
        return conversationRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(this::toSummary)
                .toList();
    }

    /**
     * Creates a new conversation for the user.
     *
     * @param userId   Owner user ID.
     * @param rawTitle Optional initial title.
     * @return Created conversation summary.
     */
    public ConversationSummaryDto create(UUID userId, String rawTitle) {
        Instant now = Instant.now();
        String title = sanitizeTitle(rawTitle, true);
        Conversation saved = conversationRepository.save(
                new Conversation(UUID.randomUUID(), userId, title, now, now)
        );
        return toSummary(saved);
    }

    /**
     * Returns a conversation and its ordered messages if owned by the user.
     *
     * @param userId         Owner user ID.
     * @param conversationId Conversation ID.
     * @return Full conversation detail.
     */
    public ConversationDetailDto get(UUID userId, UUID conversationId) {
        Conversation conversation = requireOwned(userId, conversationId);
        List<ConversationMessageDto> messages = messageRepository
                .findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .map(this::toMessageDto)
                .toList();
        return new ConversationDetailDto(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt(),
                messages
        );
    }

    /**
     * Renames a conversation owned by the user.
     *
     * @param userId         Owner user ID.
     * @param conversationId Conversation ID.
     * @param rawTitle       New non-blank title.
     * @return Updated conversation summary.
     */
    public ConversationSummaryDto rename(UUID userId, UUID conversationId, String rawTitle) {
        Conversation conversation = requireOwned(userId, conversationId);
        conversation.setTitle(sanitizeTitle(rawTitle, false));
        conversation.setUpdatedAt(Instant.now());
        return toSummary(conversationRepository.save(conversation));
    }

    /**
     * Deletes a conversation (and cascading messages) owned by the user.
     *
     * @param userId         Owner user ID.
     * @param conversationId Conversation ID.
     */
    public void delete(UUID userId, UUID conversationId) {
        Conversation conversation = requireOwned(userId, conversationId);
        conversationRepository.delete(conversation);
    }

    /**
     * Verifies a conversation exists and belongs to the user.
     *
     * @param userId         Owner user ID.
     * @param conversationId Conversation ID.
     * @return Owned {@link Conversation}.
     */
    public Conversation requireOwned(UUID userId, UUID conversationId) {
        return conversationRepository.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new NoSuchElementException("Conversation not found."));
    }

    /**
     * Normalizes and validates a conversation title.
     *
     * @param rawTitle      Raw title input.
     * @param allowFallback Whether blank input falls back to {@link #DEFAULT_TITLE}.
     * @return Trimmed title capped at {@link #MAX_TITLE_LENGTH} chars.
     */
    private String sanitizeTitle(String rawTitle, boolean allowFallback) {
        String trimmed = rawTitle == null ? "" : rawTitle.trim();
        if (trimmed.isEmpty()) {
            if (allowFallback) {
                return DEFAULT_TITLE;
            }
            throw new IllegalArgumentException("Conversation title must not be blank.");
        }
        return trimmed.length() > MAX_TITLE_LENGTH ? trimmed.substring(0, MAX_TITLE_LENGTH) : trimmed;
    }

    /**
     * Maps a conversation entity to its summary DTO.
     *
     * @param c Conversation entity.
     * @return Summary DTO.
     */
    private ConversationSummaryDto toSummary(Conversation c) {
        return new ConversationSummaryDto(c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt());
    }

    /**
     * Maps a message entity to its DTO, parsing optional JSON {@code apodCards}.
     *
     * @param message Message entity.
     * @return Message DTO.
     */
    private ConversationMessageDto toMessageDto(ConversationMessage message) {
        Object parsedCards = null;
        if (message.getApodCards() != null && !message.getApodCards().isBlank()) {
            try {
                parsedCards = objectMapper.readValue(message.getApodCards(), Object.class);
            } catch (JsonProcessingException ignored) {
                parsedCards = null;
            }
        }
        return new ConversationMessageDto(
                message.getId(),
                message.getRole(),
                message.getContent(),
                parsedCards,
                message.getCreatedAt()
        );
    }
}
