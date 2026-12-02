package com.rag.ingestion.domain.common;

import com.rag.ingestion.web.IngestionJobRequest;
import com.rag.ingestion.web.IngestionJobResponse;
import com.rag.ingestion.web.IngestionType;

import lombok.extern.slf4j.Slf4j;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
public class IngestionJobService {

    private static final DateTimeFormatter REQUEST_ID_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);
    private static final String INGESTION_REQUEST_ID = "ingestionRequestId";
    private static final String REQUEST_LABEL = "requestLabel";

    private static final Set<BatchStatus> STOPPABLE_STATUSES =
            Set.of(BatchStatus.STARTING, BatchStatus.STARTED);

    private final JobOperator jobOperator;
    private final JobRepository jobRepository;
    private final IngestionJobRegistry jobRegistry;

    public IngestionJobService(
            JobOperator jobOperator,
            JobRepository jobRepository,
            IngestionJobRegistry jobRegistry) {
        this.jobOperator = jobOperator;
        this.jobRepository = jobRepository;
        this.jobRegistry = jobRegistry;
    }

    public IngestionJobResponse start(IngestionJobRequest jobRequest) throws Exception {

        Job job = jobRegistry.getJob(jobRequest.ingestionType());

        var jobParametersBuilder = new JobParametersBuilder();

        jobRequest
                .parameters()
                .forEach((key, value) -> jobParametersBuilder.addString(key, value, true));

        String ingestionRequestId =
                generateJobIngestionRequestId(job.getName(), jobRequest.requestLabel());

        jobParametersBuilder.addString(INGESTION_REQUEST_ID, ingestionRequestId, true);

        JobParameters jobParameters = jobParametersBuilder.toJobParameters();

        jobParameters
                .getIdentifyingParameters()
                .forEach(parameter -> log.info("Job parameter: {} ", parameter));

        var jobExecution = jobOperator.start(job, jobParameters);
        var jobIngestionRequestId =
                jobExecution
                        .getJobParameters()
                        .getString(INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available.");

        return IngestionJobResponse.of(
                jobExecution.getJobInstance().getJobName(),
                jobExecution.getId(),
                jobExecution.getStatus().toString(),
                jobRequest.requestLabel(),
                jobIngestionRequestId);
    }

    public IngestionJobResponse stopByIngestionType(IngestionType ingestionType) {
        String jobName = jobRegistry.getJob(ingestionType).getName();

        return jobRepository.findRunningJobExecutions(jobName).stream()
                .filter(execution -> STOPPABLE_STATUSES.contains(execution.getStatus()))
                .max(Comparator.comparingLong(JobExecution::getId))
                .filter(this::stopExecution)
                .map(execution -> toIngestionResponse(execution, jobName))
                .orElseThrow(() ->
                        new IllegalStateException(
                                "No running job execution found for job [%s]".formatted(jobName)));
    }

    private IngestionJobResponse toIngestionResponse(JobExecution execution, String jobName) {
        String jobIngestionRequestId =
                execution
                        .getJobParameters()
                        .getString(INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available.");
        String requestLabel = execution.getJobParameters().getString(REQUEST_LABEL, "N/A");

        log.atInfo()
                .addKeyValue("jobName", jobName)
                .addKeyValue("executionId", execution.getId())
                .addKeyValue("ingestionRequestId", jobIngestionRequestId)
                .addKeyValue("jobStatus", execution.getStatus())
                .log("Stop signal sent to running ingestion job.");

        return IngestionJobResponse.of(
                execution.getJobInstance().getJobName(),
                execution.getId(),
                execution.getStatus().toString(),
                requestLabel,
                jobIngestionRequestId);
    }

    private boolean stopExecution(JobExecution execution) {
        try {
            return jobOperator.stop(execution);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to stop job execution [%d]".formatted(execution.getId()), e);
        }
    }

    private String generateJobIngestionRequestId(String jobName, String requestLabel) {
        return "%s-%s-%s-%s"
                .formatted(
                        jobName,
                        requestLabel,
                        REQUEST_ID_FORMAT.format(Instant.now()),
                        UUID.randomUUID());
    }
}
