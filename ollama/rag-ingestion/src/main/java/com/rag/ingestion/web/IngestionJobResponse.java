package com.rag.ingestion.web;

import org.jspecify.annotations.Nullable;

public record IngestionJobResponse(
        String jobName,
        Long executionId,
        String status,
        String requestLabel,
        String jobIngestionRequestId,
        @Nullable String stopReason,
        boolean stopSignalAccepted) {
    public static IngestionJobResponse of(
            String jobName,
            Long executionId,
            String status,
            String requestLabel,
            String jobIngestionRequestId,
            @Nullable String stopReason,
            boolean stopSignalAccepted) {
        return new IngestionJobResponse(
                jobName,
                executionId,
                status,
                requestLabel,
                jobIngestionRequestId,
                stopReason,
                stopSignalAccepted);
    }
}
