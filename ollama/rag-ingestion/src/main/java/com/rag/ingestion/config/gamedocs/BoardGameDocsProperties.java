package com.rag.ingestion.config.gamedocs;

import com.rag.ingestion.config.common.DecisionFilterProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

@ConfigurationProperties(prefix = "app.ingestion.board-game-docs")
@Validated
public record BoardGameDocsProperties(
        @NotNull(message = "inputDirectory must not be null.") Path inputDirectory,
        @Positive(message = "chunkSize must be a positive.") int chunkSize,
        @Positive(message = "skipLimit must be positive.") long skipLimit,
        @Name("decision-filter") @Valid @NotNull DecisionFilterProperties decisionFilter) {}
