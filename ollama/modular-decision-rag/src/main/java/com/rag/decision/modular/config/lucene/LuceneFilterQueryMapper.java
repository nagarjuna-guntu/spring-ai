package com.rag.decision.modular.config.lucene;

import org.apache.lucene.index.Term;
import org.apache.lucene.search.*;
import org.apache.lucene.util.BytesRef;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.vectorstore.filter.Filter.Expression;
import org.springframework.ai.vectorstore.filter.Filter.Group;
import org.springframework.ai.vectorstore.filter.Filter.Key;
import org.springframework.ai.vectorstore.filter.Filter.Operand;
import org.springframework.ai.vectorstore.filter.Filter.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Translates Spring AI filter expressions into Apache Lucene {@link Query} trees so search results
 * can be filtered by document metadata fields.
 */
@Component
@NullMarked
public class LuceneFilterQueryMapper {

    /**
     * Entry point: converts a Spring AI filter expression into a Lucene query, or returns {@link
     * MatchAllDocsQuery} when no filter is present.
     */
    public Query toLuceneQuery(@Nullable Expression expression) {
        return expression == null ? MatchAllDocsQuery.INSTANCE : mapOperand(expression);
    }

    /**
     * Recursively unwraps parenthesized {@link Group} nodes or dispatches leaf {@link Expression}s.
     */
    private Query mapOperand(Operand operand) {
        return switch (operand) {
            case Group(Operand content) -> mapOperand(content);
            case Expression expr -> mapExpression(expr);
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported filter operand: [%s]".formatted(operand));
        };
    }

    /**
     * Maps comparison and boolean filter operators (EQ, NE, IN, NIN, NOT, AND, OR) to Lucene
     * queries.
     */
    private Query mapExpression(Expression expr) {
        return switch (expr.type()) {
            case EQ -> buildTermQuery(expr);
            case NE -> negate(buildTermQuery(expr));
            case IN -> buildInQuery(expr);
            case NIN -> negate(buildInQuery(expr));
            case NOT ->
                    negate(
                            mapOperand(
                                    Objects.requireNonNull(
                                            expr.left(), "NOT operand must not be null")));
            case AND -> combine(expr, BooleanClause.Occur.FILTER, BooleanClause.Occur.FILTER);
            case OR -> combine(expr, BooleanClause.Occur.SHOULD, BooleanClause.Occur.SHOULD);
            default ->
                    throw new UnsupportedOperationException(
                            "Unsupported filter operator: [%s]".formatted(expr.type()));
        };
    }

    /**
     * Builds a Lucene {@link TermQuery} for exact equality ({@code field == value}) after
     * validating key and value.
     */
    private Query buildTermQuery(Expression expr) {
        return switch (expr) {
            case Expression(_, Key(String key), Value(Object value)) when !key.isBlank() ->
                    new TermQuery(new Term(key, value.toString()));
            case Expression(_, Key(String key), _) when key.isBlank() ->
                    throw new IllegalArgumentException(
                            "Filter field name must not be blank in expression: [%s]"
                                    .formatted(expr));
            default ->
                    throw new IllegalArgumentException(
                            "Invalid equality expression: [%s]".formatted(expr));
        };
    }

    /**
     * Validates an {@code IN}/{@code NIN} list expression and delegates building {@link
     * TermInSetQuery}.
     */
    private Query buildInQuery(Expression expr) {
        return switch (expr) {
            case Expression(_, Key(String key), Value(List<?> values))
                    when !key.isBlank() && !values.isEmpty() ->
                    createTermInSetQuery(expr, key, values);
            case Expression(_, Key(String key), Value(List<?> values))
                    when key.isBlank() || values.isEmpty() ->
                    throw new IllegalArgumentException(
                            "IN/NIN expression requires a non-blank field and non-empty values: [%s]"
                                    .formatted(expr));
            default ->
                    throw new IllegalArgumentException(
                            "Invalid IN/NIN expression: [%s]".formatted(expr));
        };
    }

    /**
     * Converts non-null filter values to Lucene {@link BytesRef} terms and builds a {@link
     * TermInSetQuery}.
     */
    private TermInSetQuery createTermInSetQuery(Expression expr, String key, List<?> values) {
        List<BytesRef> terms =
                values.stream()
                        .filter(Objects::nonNull)
                        .map(value -> new BytesRef(value.toString()))
                        .toList();

        if (terms.isEmpty()) {
            throw new IllegalArgumentException(
                    "IN/NIN filter values cannot all be null: [%s]".formatted(expr));
        }
        return new TermInSetQuery(key, terms);
    }

    /**
     * Wraps a query in a {@link BooleanQuery} that matches all documents ({@code MUST}) except
     * those matching {@code query} ({@code MUST_NOT}), because Lucene cannot run a standalone
     * {@code MUST_NOT}.
     */
    private Query negate(Query query) {
        return new BooleanQuery.Builder()
                .add(MatchAllDocsQuery.INSTANCE, BooleanClause.Occur.MUST)
                .add(query, BooleanClause.Occur.MUST_NOT)
                .build();
    }

    /**
     * Combines left and right operands in a {@link BooleanQuery} using the given clause occurrences
     * ({@code FILTER} for {@code AND}, {@code SHOULD} with minimum match {@code 1} for {@code OR}).
     */
    private Query combine(
            Expression expr, BooleanClause.Occur leftOccur, BooleanClause.Occur rightOccur) {
        var builder =
                new BooleanQuery.Builder()
                        .add(mapOperand(Objects.requireNonNull(expr.left())), leftOccur)
                        .add(mapOperand(Objects.requireNonNull(expr.right())), rightOccur);

        if (leftOccur == BooleanClause.Occur.SHOULD) {
            builder.setMinimumNumberShouldMatch(1);
        }
        return builder.build();
    }
}
