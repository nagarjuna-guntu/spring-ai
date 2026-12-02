package com.rag.ingestion.config.springdocs;

import com.rag.ingestion.batch.common.DocumentDecisionFilterItemProcessor;
import com.rag.ingestion.batch.springdocs.SpringBootDocFile;
import com.rag.ingestion.batch.springdocs.SpringBootDocsItemProcessor;
import com.rag.ingestion.config.common.DocumentDecisionFilterItemProcessorFactory;
import com.rag.ingestion.domain.file.FileIngestionResult;

import org.springframework.batch.infrastructure.item.support.CompositeItemProcessor;
import org.springframework.batch.infrastructure.item.support.builder.CompositeItemProcessorBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SpringBootDocsCompositeItemProcessorConfig {

    private final SpringBootDocsProperties springBootDocsProperties;

    public SpringBootDocsCompositeItemProcessorConfig(
            SpringBootDocsProperties springBootDocsProperties) {
        this.springBootDocsProperties = springBootDocsProperties;
    }

    @Bean("springDocsDecisionFilterItemProcessor")
    DocumentDecisionFilterItemProcessor springDocsDecisionFilterItemProcessor(
            DocumentDecisionFilterItemProcessorFactory factory) {

        return factory.createProcessor(
                springBootDocsProperties.decisionFilter(), "spring-boot-docs");
    }

    @Bean("springDocsCompositeItemProcessor")
    CompositeItemProcessor<SpringBootDocFile, FileIngestionResult> springDocsCompositeItemProcessor(
            SpringBootDocsItemProcessor springBootDocsItemProcessor,
            @Qualifier("springDocsDecisionFilterItemProcessor")
                    DocumentDecisionFilterItemProcessor springDocsDecisionFilterItemProcessor) {
        return new CompositeItemProcessorBuilder<SpringBootDocFile, FileIngestionResult>()
                .delegates(springBootDocsItemProcessor, springDocsDecisionFilterItemProcessor)
                .build();
    }
}
