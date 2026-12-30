package com.onfilm.apodbackend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Summary representation of a conversation for sidebar listing.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationSummaryDto {
    private UUID id;
    private String title;
    private Instant createdAt;
    private Instant updatedAt;
}
