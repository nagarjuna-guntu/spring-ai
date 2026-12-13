package com.rag.ingestion.domain.common;

import com.rag.ingestion.domain.error.IngestionJobAlreadyRunningException;
import com.rag.ingestion.domain.error.IngestionJobExecutionNotFoundException;
import com.rag.ingestion.domain.error.IngestionJobNotStoppableException;
import com.rag.ingestion.web.IngestionJobRequest;
import com.rag.ingestion.web.IngestionJobResponse;
import com.rag.ingestion.web.IngestionJobStatusResponse;
import com.rag.ingestion.web.IngestionType;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.Nullable;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionNotRunningException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.resilience.annotation.ConcurrencyLimit;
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

    @ConcurrencyLimit(1)
    public IngestionJobResponse startIngestionJob(IngestionJobRequest jobRequest) throws Exception {
        Job job = jobRegistry.getJob(jobRequest.ingestionType());
        boolean isAlreadyRunning =
                jobRepository.findRunningJobExecutions(job.getName()).stream()
                        .anyMatch(execution ->
                                Set.of(
                                                BatchStatus.STARTING,
                                                BatchStatus.STARTED,
                                                BatchStatus.STOPPING)
                                        .contains(execution.getStatus()));
        if (isAlreadyRunning) {
            throw new IngestionJobAlreadyRunningException(job.getName());
        }
        var jobParametersBuilder = new JobParametersBuilder();
        jobParametersBuilder.addString(REQUEST_LABEL, jobRequest.requestLabel(), false);
        String ingestionRequestId =
                createIngestionRequestId(job.getName(), jobRequest.requestLabel());
        jobParametersBuilder.addString(INGESTION_REQUEST_ID, ingestionRequestId, true);
        JobParameters jobParameters = jobParametersBuilder.toJobParameters();
        var jobExecution = jobOperator.start(job, jobParameters);
        var jobIngestionRequestId =
                jobExecution
                        .getJobParameters()
                        .getString(INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available.");
        log.atInfo()
                .addKeyValue("jobName", jobExecution.getJobInstance().getJobName())
                .addKeyValue("executionId", jobExecution.getId())
                .addKeyValue("ingestionRequestId", jobIngestionRequestId)
                .log("Ingestion job submitted.");

        return toIngestionJobResponse(jobExecution, null, false);
    }

    public IngestionJobResponse requestStopByIngestionType(
            IngestionType ingestionType, @Nullable String reason) {
        String jobName = jobRegistry.getJob(ingestionType).getName();

        JobExecution execution =
                jobRepository.findRunningJobExecutions(jobName).stream()
                        .filter(jobExecution ->
                                STOPPABLE_STATUSES.contains(jobExecution.getStatus()))
                        .max(Comparator.comparingLong(JobExecution::getId))
                        .filter(this::requestExecutionStop)
                        .orElseThrow(() -> new IngestionJobNotStoppableException(jobName));
        String jobIngestionRequestId =
                execution
                        .getJobParameters()
                        .getString(INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available.");
        log.atInfo()
                .addKeyValue("jobName", jobName)
                .addKeyValue("executionId", execution.getId())
                .addKeyValue("ingestionRequestId", jobIngestionRequestId)
                .addKeyValue("jobStatus", execution.getStatus())
                .addKeyValue("stopReason", reason)
                .log("Stop signal sent to running ingestion job.");

        return toIngestionJobResponse(execution, reason, true);
    }

    public IngestionJobStatusResponse getIngestionExecutionStatus(long executionId) {
        JobExecution execution = jobRepository.getJobExecution(executionId);
        if (execution == null) {
            throw new IngestionJobExecutionNotFoundException(executionId);
        }

        var jobParameters = execution.getJobParameters();
        return new IngestionJobStatusResponse(
                execution.getJobInstance().getJobName(),
                execution.getId(),
                execution.getStatus().toString(),
                jobParameters.getString(REQUEST_LABEL, "N/A"),
                jobParameters.getString(
                        INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available."),
                execution.getStartTime(),
                execution.getEndTime());
    }

    private IngestionJobResponse toIngestionJobResponse(
            JobExecution execution, @Nullable String reason, boolean stopSignalAccepted) {

        var jobParameters = execution.getJobParameters();

        String jobIngestionRequestId =
                jobParameters.getString(
                        INGESTION_REQUEST_ID, "Job Ingestion Request ID Not Available.");
        String requestLabel = jobParameters.getString(REQUEST_LABEL, "N/A");

        return IngestionJobResponse.of(
                execution.getJobInstance().getJobName(),
                execution.getId(),
                execution.getStatus().toString(),
                requestLabel,
                jobIngestionRequestId,
                reason,
                stopSignalAccepted);
    }

    private boolean requestExecutionStop(JobExecution execution) {
        try {
            return jobOperator.stop(execution);
        } catch (JobExecutionNotRunningException exception) {
            throw new IngestionJobNotStoppableException(execution.getJobInstance().getJobName());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to stop job execution [%d]".formatted(execution.getId()), e);
        }
    }

    private String createIngestionRequestId(String jobName, String requestLabel) {
        return "%s-%s-%s-%s"
                .formatted(
                        jobName,
                        requestLabel,
                        REQUEST_ID_FORMAT.format(Instant.now()),
                        UUID.randomUUID());
    }
}
