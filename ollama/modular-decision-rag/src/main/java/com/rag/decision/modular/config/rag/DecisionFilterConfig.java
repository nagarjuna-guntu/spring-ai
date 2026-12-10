package com.rag.decision.modular.config.rag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.ai.rag.postretrieval.document.DecisionDocumentFilter;
import org.springframework.boot.context.properties.bind.DefaultValue;

public record DecisionFilterConfig(
        @DefaultValue("false") boolean dropDocsOnFail,
        @Positive @DefaultValue("4") int concurrencyLimit,
        @DefaultValue("false") boolean enableVirtualThreads,
        @Positive @DefaultValue("2") long timeout,
        @Valid @NotNull PolicyConfig policy) {

    public DecisionDocumentFilter.Policy toDecisionPolicy() {
        return new DecisionDocumentFilter.Policy(
                policy.injection(), policy.contradiction(), policy.relevance(), policy.evidence());
    }

    public record PolicyConfig(
            @DefaultValue("0.80") double injection,
            @DefaultValue("0.75") double contradiction,
            @DefaultValue("0.45") double relevance,
            @DefaultValue("0.55") double evidence) {}
}
