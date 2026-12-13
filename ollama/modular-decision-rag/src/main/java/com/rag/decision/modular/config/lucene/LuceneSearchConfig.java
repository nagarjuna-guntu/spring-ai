package com.rag.decision.modular.config.lucene;

import com.rag.decision.modular.domain.lucene.LuceneSearchService;
import com.rag.decision.modular.domain.lucene.LuceneSearchServiceFactory;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LuceneSearchConfig {

    private final LuceneProperties luceneProperties;

    public LuceneSearchConfig(LuceneProperties luceneProperties) {
        this.luceneProperties = luceneProperties;
    }

    @Bean(destroyMethod = "close")
    public StandardAnalyzer luceneAnalyzer() {
        return new StandardAnalyzer();
    }

    @Bean
    public LuceneSearchServiceFactory luceneSearchServiceFactory(Analyzer luceneAnalyzer) {
        return new LuceneSearchServiceFactory(luceneAnalyzer);
    }

    @Bean(name = "boardGameLuceneSearch", destroyMethod = "close")
    public LuceneSearchService boardGameLuceneSearch(LuceneSearchServiceFactory factory) {
        return factory.openSearchService(luceneProperties.boardGames().indexPath());
    }

    @Bean(name = "springDocsLuceneSearch", destroyMethod = "close")
    public LuceneSearchService springDocsLuceneSearch(LuceneSearchServiceFactory factory) {
        return factory.openSearchService(luceneProperties.springDocs().indexPath());
    }
}
