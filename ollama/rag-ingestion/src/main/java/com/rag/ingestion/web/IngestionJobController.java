package com.rag.ingestion.web;

import com.rag.ingestion.domain.common.IngestionJobService;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ingestion/jobs")
public class IngestionJobController {
    private final IngestionJobService ingestionJobService;

    public IngestionJobController(IngestionJobService ingestionJobService) {
        this.ingestionJobService = ingestionJobService;
    }

    @PostMapping
    public IngestionJobResponse startIngestionJob(@RequestBody IngestionJobRequest request)
            throws Exception {
        return ingestionJobService.start(request);
    }

    @PostMapping("/stop")
    public IngestionJobResponse stopIngestionJob(
            @RequestBody @Valid StopIngestionJobRequest request) {
        return ingestionJobService.stopByIngestionType(request.ingestionType());
    }
}
