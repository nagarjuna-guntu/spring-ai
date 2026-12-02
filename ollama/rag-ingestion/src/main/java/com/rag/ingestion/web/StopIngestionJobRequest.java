package com.rag.ingestion.web;

import jakarta.validation.constraints.NotNull;

public record StopIngestionJobRequest(
        @NotNull(message = "ingestionType is required") IngestionType ingestionType,
        String reason) {}
