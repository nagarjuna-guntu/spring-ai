package com.rag.ingestion.config.gamedocs;

import com.rag.ingestion.batch.common.DocumentDecisionFilterItemProcessor;
import com.rag.ingestion.batch.gamedocs.BoardGameDocumentItemProcessor;
import com.rag.ingestion.batch.gamedocs.BoardGameFile;
import com.rag.ingestion.config.common.DocumentDecisionFilterItemProcessorFactory;
import com.rag.ingestion.domain.file.FileIngestionResult;

import org.springframework.batch.infrastructure.item.support.CompositeItemProcessor;
import org.springframework.batch.infrastructure.item.support.builder.CompositeItemProcessorBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BoardGameCompositeItemProcessorConfig {

    private final BoardGameDocsProperties boardGameDocsProperties;

    public BoardGameCompositeItemProcessorConfig(BoardGameDocsProperties boardGameDocsProperties) {
        this.boardGameDocsProperties = boardGameDocsProperties;
    }

    @Bean("boardGameDecisionFilterItemProcessor")
    public DocumentDecisionFilterItemProcessor boardGameDecisionFilterItemProcessor(
            DocumentDecisionFilterItemProcessorFactory factory) {
        return factory.createProcessor(boardGameDocsProperties.decisionFilter(), "board-games");
    }

    @Bean("boardGameCompositeItemProcessor")
    public CompositeItemProcessor<BoardGameFile, FileIngestionResult>
            boardGameCompositeItemProcessor(
                    BoardGameDocumentItemProcessor boardGameDocumentItemProcessor,
                    @Qualifier("boardGameDecisionFilterItemProcessor")
                            DocumentDecisionFilterItemProcessor
                                    boardGameDecisionFilterItemProcessor) {
        return new CompositeItemProcessorBuilder<BoardGameFile, FileIngestionResult>()
                .delegates(boardGameDocumentItemProcessor, boardGameDecisionFilterItemProcessor)
                .build();
    }
}
