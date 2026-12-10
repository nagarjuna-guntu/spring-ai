package com.rag.decision.modular.config.rag;

import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

public record LlmRerankerConfig(
        @Positive @DefaultValue("4") int topK, @Positive @DefaultValue("70") int minimumScore) {}
