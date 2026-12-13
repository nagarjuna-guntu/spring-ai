package com.rag.decision.modular.config.common;

import com.rag.decision.modular.config.lucene.LuceneFilterQueryMapper;
import com.rag.decision.modular.domain.lucene.LuceneSearchService;

import lombok.extern.slf4j.Slf4j;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;

@NullMarked
@Slf4j
public class HybridDocumentRetriever implements DocumentRetriever {

    private final VectorStore vectorStore;
    private final LuceneSearchService luceneSearch;
    private final LuceneFilterQueryMapper luceneFilterQueryMapper;
    private final int searchTopK;
    private final int fusionTopK;

    public HybridDocumentRetriever(
            VectorStore vectorStore,
            LuceneSearchService luceneSearch,
            LuceneFilterQueryMapper luceneFilterQueryMapper,
            int searchTopK,
            int fusionTopK) {

        this.vectorStore = Objects.requireNonNull(vectorStore, "vectorStore must not be null");
        this.luceneSearch = Objects.requireNonNull(luceneSearch, "luceneSearch must not be null");
        this.luceneFilterQueryMapper =
                Objects.requireNonNull(
                        luceneFilterQueryMapper, "luceneFilterQueryMapper must not be null");
        Assert.isTrue(searchTopK > 0, "topK must be greater than zero");
        Assert.isTrue(fusionTopK > 0, "fusedTopK must be greater than zero");
        this.searchTopK = searchTopK;
        this.fusionTopK = fusionTopK;
    }

    private static List<String> documentIds(List<Document> docs) {
        return docs.stream().map(Document::getId).toList();
    }

    @Override
    public List<Document> retrieve(org.springframework.ai.rag.Query query) {
        Assert.notNull(query, "query must not be null");
        Assert.hasText(query.text(), "query text must not be blank.");

        Filter.@Nullable Expression filter = extractFilterExpression(query);
        org.apache.lucene.search.Query luceneFilter = luceneFilterQueryMapper.toLuceneQuery(filter);

        log.atDebug()
                .addKeyValue("queryText", query.text())
                .addKeyValue("filter", filter)
                .addKeyValue("luceneFilter", luceneFilter.toString())
                .addKeyValue("topK", searchTopK)
                .log("Starting hybrid document retrieval.");

        List<List<Document>> result = searchBothBackends(query.text(), filter, luceneFilter);
        List<Document> fusedWithRrf = fuseWithRrf(result, fusionTopK);

        int vectorHits = result.get(0).isEmpty() ? 0 : result.get(0).size();
        int luceneHits = result.get(1).isEmpty() ? 0 : result.get(1).size();

        log.atInfo()
                .addKeyValue("vectorHits", vectorHits)
                .addKeyValue("luceneHits", luceneHits)
                .addKeyValue("fusedCount", fusedWithRrf.size())
                .addKeyValue("fusedDocIds", documentIds(fusedWithRrf))
                .log("Completed hybrid document retrieval.");

        return fusedWithRrf;
    }

    @SuppressWarnings("preview")
    private List<List<Document>> searchBothBackends(
            String queryText,
            Filter.@Nullable Expression vectorFilter,
            org.apache.lucene.search.Query luceneFilter) {

        try (var scope =
                StructuredTaskScope.open(
                        StructuredTaskScope.Joiner.<List<Document>>allSuccessfulOrThrow())) {

            scope.fork(() -> searchVectorStore(queryText, vectorFilter));
            scope.fork(() -> searchLuceneIndex(queryText, luceneFilter));

            return scope.join();

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.atError().setCause(exception).log("Hybrid document retrieval was interrupted.");
            throw new IllegalStateException(
                    "Hybrid document retrieval was interrupted.", exception);
        } catch (ExecutionException exception) {
            log.atError()
                    .setCause(exception.getCause())
                    .log("One or more hybrid search backends failed.");
            throw new IllegalStateException(
                    "One or more hybrid search backends failed.", exception.getCause());
        }
    }

    private List<Document> searchVectorStore(
            String queryText, Filter.@Nullable Expression filter) {
        SearchRequest searchRequest = buildSearchRequest(queryText, filter);
        List<Document> docs = vectorStore.similaritySearch(searchRequest);
        log.atDebug()
                .addKeyValue("backend", "pgvector")
                .addKeyValue("hitCount", docs.size())
                .addKeyValue("docIds", documentIds(docs))
                .log("Vector store search completed.");
        return docs;
    }

    private List<Document> searchLuceneIndex(
            String queryText, org.apache.lucene.search.Query luceneFilter) {
        List<Document> docs = luceneSearch.search(queryText, searchTopK, luceneFilter);
        log.atDebug()
                .addKeyValue("backend", "lucene")
                .addKeyValue("hitCount", docs.size())
                .addKeyValue("docIds", documentIds(docs))
                .log("Lucene search completed.");
        return docs;
    }

    private Filter.@Nullable Expression extractFilterExpression(
            org.springframework.ai.rag.Query query) {
        Object filterValue = query.context().get(VectorStoreDocumentRetriever.FILTER_EXPRESSION);

        return switch (filterValue) {
            case null -> null;
            case Filter.Expression expression -> expression;
            case String expression when expression.isBlank() -> null;
            case String expression -> new FilterExpressionTextParser().parse(expression);
            default ->
                    throw new IllegalArgumentException(
                            "[%s] Unsupported filter expression type."
                                    .formatted(filterValue.getClass().getName()));
        };
    }

    private SearchRequest buildSearchRequest(String queryText, Filter.@Nullable Expression filter) {
        var builder = SearchRequest.builder().query(queryText).topK(searchTopK);
        if (filter != null) {
            builder.filterExpression(filter);
        }
        return builder.build();
    }

    private List<Document> fuseWithRrf(List<List<Document>> rankedLists, int fusionTopK) {
        List<Document> fusedResult = ReciprocalRankFusion.fuseRankedLists(rankedLists, fusionTopK);
        log.atDebug()
                .addKeyValue("result", "fused")
                .addKeyValue("resultCount", fusedResult.size())
                .addKeyValue("docIds", documentIds(fusedResult))
                .log("Fused Result Calculated.");
        return fusedResult;
    }
}
