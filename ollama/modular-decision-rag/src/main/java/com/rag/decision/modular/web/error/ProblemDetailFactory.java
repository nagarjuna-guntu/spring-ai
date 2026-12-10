package com.rag.decision.modular.web.error;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.time.Instant;

@NullMarked
public final class ProblemDetailFactory {

    private ProblemDetailFactory() {}

    public static ProblemDetail create(
            HttpStatus status, String errorCode, String title, String detail) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setTitle(title);
        return enrich(errorCode, problemDetail);
    }

    public static ProblemDetail enrich(String errorCode, ProblemDetail problemDetail) {
        problemDetail.setProperty("errorCode", errorCode);
        problemDetail.setProperty("timestamp", Instant.now());
        SpanContext spanContext = Span.current().getSpanContext();
        if (spanContext.isValid()) {
            problemDetail.setProperty("traceId", spanContext.getTraceId());
        }
        return problemDetail;
    }
}
