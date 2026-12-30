package com.onfilm.apodbackend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for creating or renaming a conversation.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationTitleRequest {
    private String title;
}
