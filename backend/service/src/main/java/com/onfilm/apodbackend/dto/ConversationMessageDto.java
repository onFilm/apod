package com.onfilm.apodbackend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Serialized chat message inside a conversation detail response.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationMessageDto {
    private UUID id;
    private String role;
    private String content;
    private Object apodCards;
    private Instant createdAt;
}
