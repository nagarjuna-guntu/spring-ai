package com.rag.ingestion.web;

import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;

public record IngestionJobStatusResponse(
        String jobName,
        Long executionId,
        String status,
        String requestLabel,
        String jobIngestionRequestId,
        @Nullable LocalDateTime startTime,
        @Nullable LocalDateTime endTime) {}
