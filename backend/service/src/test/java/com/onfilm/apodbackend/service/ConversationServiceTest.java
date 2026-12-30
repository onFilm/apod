package com.onfilm.apodbackend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onfilm.apodbackend.dto.ConversationDetailDto;
import com.onfilm.apodbackend.dto.ConversationSummaryDto;
import com.onfilm.apodbackend.model.Conversation;
import com.onfilm.apodbackend.model.ConversationMessage;
import com.onfilm.apodbackend.repository.ConversationMessageRepository;
import com.onfilm.apodbackend.repository.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ConversationService}.
 */
@ExtendWith(MockitoExtension.class)
class ConversationServiceTest {

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private ConversationMessageRepository messageRepository;

    private ConversationService service;

    @BeforeEach
    void setUp() {
        service = new ConversationService(conversationRepository, messageRepository, new ObjectMapper());
    }

    /**
     * Tests creating, listing, fetching, renaming, and deleting a conversation.
     */
    @Test
    void crud_withOwnedConversation_shouldSucceed() {
        UUID userId = UUID.randomUUID();
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));

        ConversationSummaryDto created = service.create(userId, "  ");
        assertEquals(ConversationService.DEFAULT_TITLE, created.getTitle());

        Conversation entity = new Conversation(created.getId(), userId, created.getTitle(), created.getCreatedAt(), created.getUpdatedAt());
        when(conversationRepository.findByUserIdOrderByUpdatedAtDesc(userId)).thenReturn(List.of(entity));
        assertEquals(1, service.list(userId).size());

        when(conversationRepository.findByIdAndUserId(entity.getId(), userId)).thenReturn(Optional.of(entity));
        ConversationMessage msg1 = new ConversationMessage(UUID.randomUUID(), entity.getId(), "user", "hi", null, Instant.now());
        ConversationMessage msg2 = new ConversationMessage(UUID.randomUUID(), entity.getId(), "assistant", "hello", "[{\"title\":\"M31\"}]", Instant.now());
        ConversationMessage msg3 = new ConversationMessage(UUID.randomUUID(), entity.getId(), "assistant", "bad json", "{oops", Instant.now());
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc(entity.getId())).thenReturn(List.of(msg1, msg2, msg3));

        ConversationDetailDto detail = service.get(userId, entity.getId());
        assertEquals(3, detail.getMessages().size());
        assertNull(detail.getMessages().get(0).getApodCards());
        assertNotNull(detail.getMessages().get(1).getApodCards());
        assertNull(detail.getMessages().get(2).getApodCards());

        ConversationSummaryDto renamed = service.rename(userId, entity.getId(), "x".repeat(200));
        assertEquals(ConversationService.MAX_TITLE_LENGTH, renamed.getTitle().length());

        service.delete(userId, entity.getId());
        verify(conversationRepository).delete(entity);

        when(conversationRepository.findById(entity.getId())).thenReturn(Optional.of(entity));
        when(messageRepository.save(any(ConversationMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        service.addMessage(entity.getId(), "user", "question", null);
        entity.setTitle(ConversationService.DEFAULT_TITLE);
        service.maybeAutoTitle(entity, "JWST Uranus");
        assertEquals("JWST Uranus", entity.getTitle());
        service.maybeAutoTitle(entity, "Should not overwrite");
        assertEquals("JWST Uranus", entity.getTitle());
        assertEquals(3, service.recentHistory(entity.getId(), 5).size());
    }

    /**
     * Tests validation and ownership errors.
     */
    @Test
    void operations_whenUnownedOrBlankTitle_shouldThrow() {
        UUID userId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        when(conversationRepository.findByIdAndUserId(convId, userId)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.get(userId, convId));

        Conversation entity = new Conversation(convId, userId, "Title", Instant.now(), Instant.now());
        when(conversationRepository.findByIdAndUserId(convId, userId)).thenReturn(Optional.of(entity));
        assertThrows(IllegalArgumentException.class, () -> service.rename(userId, convId, "   "));
    }
}
