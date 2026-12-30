package com.onfilm.apodbackend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Full conversation payload including ordered messages.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationDetailDto {
    private UUID id;
    private String title;
    private Instant createdAt;
    private Instant updatedAt;
    private List<ConversationMessageDto> messages;
}
