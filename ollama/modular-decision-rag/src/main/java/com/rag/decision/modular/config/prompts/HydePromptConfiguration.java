package com.rag.decision.modular.config.prompts;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration(proxyBeanMethods = false)
public class HydePromptConfiguration {

    @Bean("boardGameHydePrompt")
    PromptTemplate boardGameHydePrompt(
            @Value("classpath:prompts/board-games/hyde-query.st") Resource resource) {
        return PromptResourceReader.readTemplate(resource);
    }

    @Bean("springDocsHydePrompt")
    PromptTemplate springDocsHydePrompt(
            @Value("classpath:prompts/spring-docs/hyde-query.st") Resource resource) {
        return PromptResourceReader.readTemplate(resource);
    }
}
