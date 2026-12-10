package com.rag.decision.modular.config.rag;

import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

public record RetrievalConfig(
        @Positive @DefaultValue("10") int searchTopK,
        @Positive @DefaultValue("6") int fusionTopK,
        @Positive @DefaultValue("4") int joinerTopK) {}
