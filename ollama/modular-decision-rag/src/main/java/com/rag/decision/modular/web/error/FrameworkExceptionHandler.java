package com.rag.decision.modular.web.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.util.StringUtils;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

@RestControllerAdvice
@NullMarked
@Slf4j
public class FrameworkExceptionHandler extends ResponseEntityExceptionHandler {

    private static String resolveMethod(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getHttpMethod().name()
                : "UNKNOWN";
    }

    private static String resolvePath(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getRequestURI()
                : request.getDescription(false).replaceFirst("^uri=", "");
    }

    @Override
    protected ProblemDetail createProblemDetail(
            Exception ex,
            HttpStatusCode status,
            String defaultDetail,
            @Nullable String detailMessageCode,
            Object @Nullable [] detailMessageArguments,
            WebRequest request) {
        ProblemDetail problem =
                super.createProblemDetail(
                        ex,
                        status,
                        defaultDetail,
                        detailMessageCode,
                        detailMessageArguments,
                        request);
        return ProblemDetailFactory.enrich(HttpStatus.valueOf(status.value()).name(), problem);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var errorDetails =
                ex.getBindingResult().getFieldErrors().stream()
                        .collect(
                                Collectors.groupingBy(
                                        FieldError::getField,
                                        Collectors.mapping(
                                                fieldError ->
                                                        Objects.requireNonNull(
                                                                fieldError.getDefaultMessage(),
                                                                "Invalid Field %s value."
                                                                        .formatted(
                                                                                fieldError
                                                                                        .getField())),
                                                Collectors.toList())));
        ProblemDetail problem =
                ProblemDetailFactory.create(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Invalid Request",
                        "Request validation failed for one or more fields. See 'fieldErrors' for details.");
        problem.setProperty("fieldErrors", errorDetails);
        logWarn(request, "Request body validation failed.", ex);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    // 3. Query/Path Parameter Validation (@Validated on controller params) -> 400
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(
            ConstraintViolationException ex, WebRequest request) {
        var violations =
                ex.getConstraintViolations().stream()
                        .collect(
                                Collectors.groupingBy(
                                        violation ->
                                                extractParameterName(violation.getPropertyPath()),
                                        Collectors.mapping(
                                                ConstraintViolation::getMessage,
                                                Collectors.toList())));
        ProblemDetail problem =
                ProblemDetailFactory.create(
                        HttpStatus.BAD_REQUEST,
                        "CONSTRAINT_VIOLATION",
                        "Invalid Parameter",
                        "One or more request parameters failed validation.");
        problem.setProperty("errors", violations);

        logWarn(request, "Request parameter validation failed.", ex);
        return problem;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex, WebRequest request) {
        String details =
                StringUtils.hasText(ex.getMessage())
                        ? ex.getMessage()
                        : "Invalid argument or parameter.";
        logWarn(request, details, ex);
        return ProblemDetailFactory.create(
                HttpStatus.BAD_REQUEST, "ILLEGAL_ARGUMENT_ERROR", "Invalid Argument", details);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleIllegalState(IllegalStateException ex, WebRequest request) {
        String details =
                StringUtils.hasText(ex.getMessage())
                        ? ex.getMessage()
                        : "Backend returns Invalid state.";
        logWarn(request, details, ex);
        return ProblemDetailFactory.create(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "ILLEGAL_STATE_ERROR",
                "Invalid Backend State",
                details);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthentication(AuthenticationException ex, WebRequest request) {
        String details =
                StringUtils.hasText(ex.getMessage())
                        ? ex.getMessage()
                        : "Unauthenticated request rejected.";
        IO.println("Authentication error details- " + details);
        logWarn(request, "Unauthenticated request rejected.", ex);
        return ProblemDetailFactory.create(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Authentication Required",
                "Valid authentication credentials are required to access this resource.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        logWarn(request, "Forbidden request rejected.", ex);
        return ProblemDetailFactory.create(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Access Denied",
                "You do not have permission to perform this action.");
    }

    // 5. Transient Database / Connection Pool Outages -> 503 (Non-transient SQL bugs fall through
    // to 500)
    @ExceptionHandler({
        TransientDataAccessException.class,
        DataAccessResourceFailureException.class,
        DataAccessException.class
    })
    public ProblemDetail handleDatabaseUnavailable(Exception ex, WebRequest request) {
        logError(request, "Database connection or transient data access failure.", ex);
        return ProblemDetailFactory.create(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DATABASE_UNAVAILABLE",
                "Service Unavailable",
                "The database is temporarily unavailable. Please retry shortly.");
    }

    // 6. Spring AI Retries & Provider Errors -> 503 vs 502
    @ExceptionHandler(TransientAiException.class)
    public ProblemDetail handleTransientAiFailure(TransientAiException ex, WebRequest request) {
        logError(request, "Transient upstream AI failure.", ex);
        return ProblemDetailFactory.create(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AI_SERVICE_UNAVAILABLE",
                "Service Unavailable",
                "The AI service is temporarily busy or unavailable. Please retry shortly.");
    }

    @ExceptionHandler(NonTransientAiException.class)
    public ProblemDetail handleNonTransientAiFailure(
            NonTransientAiException ex, WebRequest request) {
        logError(request, "Non-transient upstream AI failure.", ex);
        return ProblemDetailFactory.create(
                HttpStatus.BAD_GATEWAY,
                "AI_PROVIDER_ERROR",
                "Bad Gateway",
                "The upstream AI provider could not fulfill the request.");
    }

    // 7. Outgoing RestClient HTTP Status & Network I/O Failures
    @ExceptionHandler(RestClientResponseException.class)
    public ProblemDetail handleRestClientResponse(
            RestClientResponseException ex, WebRequest request) {
        int statusCode = ex.getStatusCode().value();
        UpstreamErrorMapping mapped =
                switch (statusCode) {
                    case 429 ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.TOO_MANY_REQUESTS,
                                    "UPSTREAM_RATE_LIMIT",
                                    "Too many requests for the upstream. Please retry later.");
                    case 503 ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.SERVICE_UNAVAILABLE,
                                    "UPSTREAM_UNAVAILABLE",
                                    "The upstream service is temporarily unavailable. Please retry shortly.");
                    case 504 ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.GATEWAY_TIMEOUT,
                                    "UPSTREAM_TIMEOUT",
                                    "The upstream service timed out while processing the request.");
                    default ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.BAD_GATEWAY,
                                    ex.getStatusCode().is4xxClientError()
                                            ? "UPSTREAM_REJECTED_REQUEST"
                                            : "UPSTREAM_BAD_GATEWAY",
                                    "An upstream service returned an unexpected error response.");
                };
        logError(request, "Upstream HTTP error (" + statusCode + ").", ex);
        return ProblemDetailFactory.create(
                mapped.status(),
                mapped.errorCode(),
                mapped.status().getReasonPhrase(),
                mapped.details());
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ProblemDetail handleResourceAccess(ResourceAccessException ex, WebRequest request) {
        Throwable rootCause = NestedExceptionUtils.getMostSpecificCause(ex);
        UpstreamErrorMapping mapped =
                switch (rootCause) {
                    case SocketTimeoutException _, HttpTimeoutException _ ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.GATEWAY_TIMEOUT,
                                    "UPSTREAM_TIMEOUT",
                                    "The upstream service timed out while processing the request.");
                    case ConnectException _ ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.SERVICE_UNAVAILABLE,
                                    "UPSTREAM_UNREACHABLE",
                                    "Unable to establish a connection to the upstream service.");
                    default ->
                            UpstreamErrorMapping.of(
                                    HttpStatus.BAD_GATEWAY,
                                    "UPSTREAM_IO_ERROR",
                                    "A network I/O error occurred while communicating with an upstream service.");
                };

        logError(request, "Upstream network I/O failure.", ex);
        return ProblemDetailFactory.create(
                mapped.status(),
                mapped.errorCode(),
                mapped.status().getReasonPhrase(),
                mapped.details());
    }

    private void logWarn(WebRequest request, String message, Exception ex) {
        log.atWarn()
                .addKeyValue("method", resolveMethod(request))
                .addKeyValue("path", resolvePath(request))
                .addKeyValue("reason", ex.getMessage())
                .log(message);
    }

    private void logError(WebRequest request, String message, Exception ex) {
        log.atError()
                .setCause(ex)
                .addKeyValue("method", resolveMethod(request))
                .addKeyValue("path", resolvePath(request))
                .log(message);
    }

    private String extractParameterName(Path propertyPath) {
        var propertyNames =
                StreamSupport.stream(propertyPath.spliterator(), false)
                        .filter(Objects::nonNull)
                        .map(Path.Node::getName)
                        .filter(Objects::nonNull)
                        .toList();

        return propertyNames.isEmpty() ? "unknown" : propertyNames.getLast();
    }

    private record UpstreamErrorMapping(HttpStatus status, String errorCode, String details) {
        static UpstreamErrorMapping of(HttpStatus status, String errorCode, String details) {
            return new UpstreamErrorMapping(status, errorCode, details);
        }
    }
}
