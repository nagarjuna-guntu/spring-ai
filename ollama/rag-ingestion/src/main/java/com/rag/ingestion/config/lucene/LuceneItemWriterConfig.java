package com.rag.ingestion.config.lucene;

import com.rag.ingestion.batch.common.DocumentMapper;
import com.rag.ingestion.batch.lucene.LuceneIndexItemWriter;

import org.apache.lucene.index.IndexWriter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LuceneItemWriterConfig {

    @Bean("boardGameLuceneItemWriter")
    public LuceneIndexItemWriter boardGameLuceneItemWriter(
            @Qualifier("boardGameLuceneIndexWriter") IndexWriter indexWriter,
            DocumentMapper documentMapper) {
        return new LuceneIndexItemWriter(indexWriter, documentMapper);
    }

    @Bean("springDocsLuceneItemWriter")
    public LuceneIndexItemWriter springDocsLuceneItemWriter(
            @Qualifier("springDocsLuceneIndexWriter") IndexWriter indexWriter,
            DocumentMapper documentMapper) {
        return new LuceneIndexItemWriter(indexWriter, documentMapper);
    }
}
