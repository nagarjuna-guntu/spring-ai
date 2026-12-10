package com.rag.decision.modular.config.rag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.rag.spring-docs")
public record SpringDocsRagProperties(
        @Valid @NotNull QueryExpansionConfig expansion,
        @Valid @NotNull RetrievalConfig retrieval,
        @Valid @NotNull DecisionFilterConfig decisionFilter,
        @Valid @NotNull DecisionRerankerConfig decisionReranker,
        @Valid @NotNull LlmRerankerConfig llmReranker) {}
