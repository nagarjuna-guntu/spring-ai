package com.rag.decision.modular.domain.lucene;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.util.IOUtils;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.Assert;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

@NullMarked
public class LuceneSearchServiceFactory {
    private final Analyzer analyzer;

    public LuceneSearchServiceFactory(Analyzer analyzer) {
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer must not be null.");
    }

    /**
     * Validates an existing Lucene index directory on disk and opens a read-only {@link
     * LuceneSearchService} backed by a thread-safe {@link SearcherManager}.
     */
    public LuceneSearchService openSearchService(Path indexPath) {
        Assert.notNull(indexPath, "indexPath must not be null");
        Path normalizedPath = indexPath.toAbsolutePath().normalize();
        Assert.state(
                Files.isDirectory(normalizedPath),
                () -> "Lucene index directory does not exist at [%s].".formatted(normalizedPath));
        try {
            Directory directory = FSDirectory.open(normalizedPath);
            try {
                Assert.state(
                        DirectoryReader.indexExists(directory),
                        () ->
                                "Lucene index does not exist at [%s]. Run ingestion first."
                                        .formatted(normalizedPath));

                var searcherManager = new SearcherManager(directory, null);
                return new LuceneSearchService(directory, searcherManager, analyzer);
            } catch (Throwable ex) {
                IOUtils.closeWhileHandlingException(directory);
                throw ex;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Failed to open Lucene index at [%s].".formatted(normalizedPath), e);
        }
    }
}
