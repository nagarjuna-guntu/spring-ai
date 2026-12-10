package com.rag.decision.modular.config.rag;

import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

public record RetrievalConfig(
        @Positive @DefaultValue("8") int retrieverTopK,
        @Positive @DefaultValue("12") int joinerTopK) {}
