package com.rag.decision.modular.domain.lucene;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.IndexableField;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.store.Directory;
import org.apache.lucene.util.IOUtils;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

@NullMarked
public class LuceneSearchService implements Closeable {

    private static final String FIELD_DOCUMENT_ID = "documentId";
    private static final String FIELD_CONTENT = "content";
    private static final String FIELD_BM25_SCORE = "bm25_score";

    private final Directory directory;
    private final SearcherManager searcherManager;
    private final Analyzer analyzer;

    public LuceneSearchService(
            Directory directory, SearcherManager searcherManager, Analyzer analyzer)
            throws IOException {
        this.directory = Objects.requireNonNull(directory, "directory must not be null.");
        this.searcherManager =
                Objects.requireNonNull(searcherManager, "searcherManager must not be null.");
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer must not be null.");
    }

    /**
     * Executes a BM25 keyword search against the {@code content} field, constrained by {@code
     * metadataFilter}, and returns up to {@code topK} matching Spring AI Documents.
     */
    public List<Document> search(@Nullable String queryText, int topK, Query metadataFilter) {
        Assert.notNull(metadataFilter, "metadataFilter must not be null");

        if (queryText == null || queryText.isBlank() || topK <= 0) {
            return List.of();
        }

        return parseQuery(queryText)
                .map(query -> applyMetadataFilter(query, metadataFilter))
                .map(finalQuery -> executeSearch(finalQuery, topK))
                .orElseGet(List::of);
    }

    /**
     * Step 1: Escapes special Lucene syntax characters and analyzes {@code queryText} into a Query.
     * Returns {@link Optional#empty()} if all terms are removed as stop words (MatchNoDocsQuery).
     */
    private Optional<Query> parseQuery(String queryText) {
        try {
            // QueryParser is not thread-safe, so a fresh instance is created per search.
            var parser = new QueryParser(FIELD_CONTENT, analyzer);
            Query query = parser.parse(QueryParser.escape(queryText));
            return switch (query) {
                case MatchNoDocsQuery _ -> Optional.empty();
                case Query validQuery -> Optional.of(validQuery);
            };
        } catch (ParseException e) {
            throw new IllegalArgumentException(
                    "Failed to parse Lucene query: [%s] ".formatted(queryText), e);
        }
    }

    /**
     * Combines the scored text query ({@code MUST}) with a non-scoring metadata {@code FILTER}
     * clause, or skips wrapping when {@code metadataFilter} is {@link MatchAllDocsQuery}.
     */
    private Query applyMetadataFilter(Query textQuery, Query metadataFilter) {
        return switch (metadataFilter) {
            case MatchAllDocsQuery _ -> textQuery;
            case Query filter ->
                    new BooleanQuery.Builder()
                            .add(textQuery, BooleanClause.Occur.MUST)
                            .add(filter, BooleanClause.Occur.FILTER)
                            .build();
        };
    }

    /**
     * Step1: Refreshes the index view to pick up newly committed segments, borrows a thread-safe
     * IndexSearcher, and guarantees its release back to SearcherManager.
     */
    private List<Document> executeSearch(Query query, int topK) {
        try {
            searcherManager.maybeRefresh();
            IndexSearcher searcher = searcherManager.acquire();
            try {
                return searchDocuments(searcher, query, topK);
            } finally {
                searcherManager.release(searcher);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Lucene BM25 search failed.", e);
        }
    }

    /**
     * Runs the BM25 top-K search and maps each scored Lucene hit into a Spring AI Document,
     * skipping any malformed hits missing required fields.
     */
    private List<Document> searchDocuments(IndexSearcher searcher, Query query, int topK)
            throws IOException {
        StoredFields storedFields = searcher.storedFields();
        TopDocs topDocs = searcher.search(query, topK);
        ScoreDoc[] scoreDocs = topDocs.scoreDocs;
        return Arrays.stream(scoreDocs)
                .map(scoreDoc -> toSpringDocument(storedFields, scoreDoc))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Step3: Loads the stored fields for a single Lucene hit ({@link ScoreDoc}) and converts it
     * into a Spring AI {@link Document}, returning {@code null} if {@code documentId} or {@code
     * content} is blank.
     */
    private @Nullable Document toSpringDocument(StoredFields storedFields, ScoreDoc scoreDoc) {
        org.apache.lucene.document.Document luceneDocument =
                loadLuceneDocument(storedFields, scoreDoc.doc);
        ScoredDocument storedChunk =
                ScoredDocument.of(
                        luceneDocument.get(FIELD_DOCUMENT_ID), luceneDocument.get(FIELD_CONTENT));

        return switch (storedChunk) {
            case ScoredDocument(var id, var content)
                    when StringUtils.hasText(id) && StringUtils.hasText(content) ->
                    Document.builder()
                            .id(id)
                            .text(content)
                            .metadata(extractMetadata(luceneDocument.getFields(), scoreDoc.score))
                            .build();
            case ScoredDocument(_, _) -> null; // Skip documents with missing ID or content
        };
    }

    /** Reads the stored Lucene document for an internal segment {@code docId}. */
    private org.apache.lucene.document.Document loadLuceneDocument(
            StoredFields storedFields, int docId) {
        try {
            return storedFields.document(docId);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Failed to read stored Lucene document with id [%d] :".formatted(docId), e);
        }
    }

    /**
     * Copies stored string and numeric fields (excluding {@code documentId} and {@code content})
     * into the Spring AI metadata map alongside the {@code bm25_score}.
     */
    private Map<String, Object> extractMetadata(List<IndexableField> fields, float bm25Score) {
        Map<String, Object> metadata = new HashMap<>();

        for (IndexableField field : fields) {
            switch (field.name()) {
                case FIELD_DOCUMENT_ID,
                        FIELD_CONTENT -> {} // Already mapped to Document id and text.
                case String metadataKey when field.stringValue() != null ->
                        metadata.put(metadataKey, field.stringValue());
                case String metadataKey when field.numericValue() != null ->
                        metadata.put(metadataKey, field.numericValue());
                default -> {} // Ignore binary or null-valued stored fields.
            }
        }
        // Keep the retrieval score separate from the original ingestion metadata.
        metadata.put(FIELD_BM25_SCORE, bm25Score);
        return metadata;
    }

    @Override
    public void close() throws IOException {
        IOUtils.close(searcherManager, directory);
    }

    private record ScoredDocument(@Nullable String documentId, @Nullable String content) {
        static ScoredDocument of(@Nullable String documentId, @Nullable String content) {
            return new ScoredDocument(documentId, content);
        }
    }
}
