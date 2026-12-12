package com.rag.ingestion.web.error;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.time.Instant;

@NullMarked
public class ProblemDetailFactory {
    private static final String CODE_PROPERTY = "code";

    private ProblemDetailFactory() {}

    public static ProblemDetail create(
            HttpStatus status, String code, String title, String detail) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setTitle(title);
        problemDetail.setProperty(CODE_PROPERTY, code);
        problemDetail.setProperty("timestamp", Instant.now());
        SpanContext spanContext = Span.current().getSpanContext();
        if (spanContext.isValid()) {
            problemDetail.setProperty("traceId", spanContext.getTraceId());
        }
        return problemDetail;
    }
}
