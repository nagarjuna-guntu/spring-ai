package com.rag.decision.modular.config.rag;

import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.bind.DefaultValue;

public record QueryExpansionConfig(
        @Positive @DefaultValue("3") int numberOfQueries,
        @DefaultValue("true") boolean includeOriginal) {}
