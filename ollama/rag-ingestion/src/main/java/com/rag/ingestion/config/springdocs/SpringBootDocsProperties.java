package com.rag.ingestion.config.springdocs;

import com.rag.ingestion.config.common.DecisionFilterProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;

@ConfigurationProperties(prefix = "app.ingestion.spring-docs")
@Validated
public record SpringBootDocsProperties(
        @NotNull(message = "rootDirectory must not be null.") Path rootDirectory,
        @NotBlank(message = "framework must not be blank.") String framework,
        @NotBlank(message = "version must not be blank.") String version,
        @Positive(message = "chunkSize must be a positive.") int chunkSize,
        @Positive(message = "skipLimit must be a positive.") long skipLimit,
        @Name("decision-filter") @Valid @NotNull DecisionFilterProperties decisionFilter) {}
