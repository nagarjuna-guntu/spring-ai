package com.rag.decision.modular.config.common;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.expansion.QueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Objects;

@NullMarked
public class HydeQueryExpander implements QueryExpander {

    private final QueryTransformer hydeQueryTransformer;
    private final boolean includeOriginalQuery;

    public HydeQueryExpander(QueryTransformer hydeQueryTransformer, boolean includeOriginalQuery) {
        this.hydeQueryTransformer =
                Objects.requireNonNull(
                        hydeQueryTransformer, "hydeQueryTransformer must not be null");
        this.includeOriginalQuery = includeOriginalQuery;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public List<Query> expand(Query query) {
        Assert.notNull(query, "query must not be null");
        Assert.hasText(query.text(), "query text must not be null or empty");

        Query transformedQuery = hydeQueryTransformer.transform(query);
        return this.includeOriginalQuery
                ? List.of(query, transformedQuery)
                : List.of(transformedQuery);
    }

    public static final class Builder {

        private @Nullable QueryTransformer hydeQueryTransformer;
        private boolean includeOriginalQuery = true;

        private Builder() {}

        public Builder hydeQueryTransformer(QueryTransformer hydeQueryTransformer) {
            this.hydeQueryTransformer = Objects.requireNonNull(hydeQueryTransformer);
            return this;
        }

        public Builder includeOriginalQuery(boolean includeOriginalQuery) {
            this.includeOriginalQuery = includeOriginalQuery;
            return this;
        }

        public HydeQueryExpander build() {
            Assert.notNull(hydeQueryTransformer, "hydeQueryTransformer must not be null");
            return new HydeQueryExpander(this.hydeQueryTransformer, this.includeOriginalQuery);
        }
    }
}
