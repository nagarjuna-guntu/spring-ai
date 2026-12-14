package com.rag.decision.modular.config.prompts;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
public class AssistantPromptConfiguration {

    @Bean("boardGameSystemPrompt")
    String boardGameSystemPrompt(
            @Value("classpath:prompts/board-games/assistant-system.st") Resource resource) {
        return PromptResourceReader.readRequiredPrompt(resource);
    }

    @Bean("springDocsSystemPrompt")
    String springDocsSystemPrompt(
            @Value("classpath:prompts/spring-docs/assistant-system.st") Resource source) {
        return PromptResourceReader.readRequiredPrompt(source);
    }
}
