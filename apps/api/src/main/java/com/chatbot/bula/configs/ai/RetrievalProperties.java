package com.chatbot.bula.configs.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag.retrieval")
public record RetrievalProperties(

        int totalLimit,
        int perQuery,
        int maxExpansions,
        boolean splitByDocument,
        Double relativeCutoff

) {
}
