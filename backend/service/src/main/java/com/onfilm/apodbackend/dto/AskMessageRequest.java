package com.onfilm.apodbackend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for sending a prompt into a conversation.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AskMessageRequest {
    private String content;
}
