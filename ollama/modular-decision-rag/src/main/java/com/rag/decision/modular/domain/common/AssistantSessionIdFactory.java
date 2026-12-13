package com.rag.decision.modular.domain.common;

import org.springframework.stereotype.Component;

@Component
public class AssistantSessionIdFactory {

    public String forBoardGame(String username, String gameId) {
        return "games:%s:%s".formatted(username, gameId);
    }

    public String forSpringDocs(String username) {
        return "spring-docs:%s".formatted(username);
    }
}
