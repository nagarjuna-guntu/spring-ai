package com.rag.decision.modular.config.prompts;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration(proxyBeanMethods = false)
public class LlmRelevancePromptConfiguration {

    @Bean("llmRelevanceRerankerPrompt")
    PromptTemplate llmRelevanceRerankerPrompt(
            @Value("classpath:prompts/common/llm-relevance-reranker.st") Resource resource) {
        return PromptResourceReader.readTemplate(resource);
    }
}
