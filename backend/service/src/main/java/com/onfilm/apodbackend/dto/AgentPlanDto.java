package com.onfilm.apodbackend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Structured query plan returned by the stateless Python agent {@code POST /plan} endpoint.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AgentPlanDto {
    private String endpoint;
    private String intent;
    private Map<String, Object> params;
    @JsonProperty("clarification_question")
    private String clarificationQuestion;
    @JsonProperty("suggested_title")
    private String suggestedTitle;
}
