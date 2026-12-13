package com.rag.ingestion.config.common;

import com.rag.ingestion.batch.gamedocs.BoardGameVectorStoreItemWriter;
import com.rag.ingestion.batch.lucene.LuceneIndexItemWriter;
import com.rag.ingestion.batch.springdocs.SpringBootDocsVectorStoreItemWriter;
import com.rag.ingestion.domain.file.FileIngestionResult;

import org.springframework.batch.infrastructure.item.support.CompositeItemWriter;
import org.springframework.batch.infrastructure.item.support.builder.CompositeItemWriterBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CompositeWriterConfig {

    @Bean("boardGameCompositeItemWriter")
    public CompositeItemWriter<FileIngestionResult> boardGameCompositeItemWriter(
            BoardGameVectorStoreItemWriter boardGameVectorStoreItemWriter,
            @Qualifier("boardGameLuceneItemWriter") LuceneIndexItemWriter luceneItemWriter) {
        return new CompositeItemWriterBuilder<FileIngestionResult>()
                .delegates(boardGameVectorStoreItemWriter, luceneItemWriter)
                .build();
    }

    @Bean("springDocsCompositeItemWriter")
    public CompositeItemWriter<FileIngestionResult> springDocsCompositeItemWriter(
            SpringBootDocsVectorStoreItemWriter springBootDocsVectorStoreItemWriter,
            @Qualifier("springDocsLuceneItemWriter") LuceneIndexItemWriter luceneItemWriter) {
        return new CompositeItemWriterBuilder<FileIngestionResult>()
                .delegates(springBootDocsVectorStoreItemWriter, luceneItemWriter)
                .build();
    }
}
