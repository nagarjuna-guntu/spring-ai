package com.rag.decision.modular.config.rag;

import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

public final class RetrievalMetadataFilters {
    private RetrievalMetadataFilters() {}

    public static Filter.Expression springDocsFilterExpression() {
        var filter = new FilterExpressionBuilder();
        return filter.and(
                        filter.eq("documentType", "SPRING_BOOT_DOC"),
                        filter.eq("quality_passed", true))
                .build();
    }

    public static Filter.Expression boardGameFilterExpression(String normalizedGameId) {
        var filter = new FilterExpressionBuilder();
        return filter.and(
                        filter.eq("documentType", "RULEBOOK"),
                        filter.and(
                                filter.eq("quality_passed", true),
                                filter.eq("gameId", normalizedGameId)))
                .build();
    }
}
