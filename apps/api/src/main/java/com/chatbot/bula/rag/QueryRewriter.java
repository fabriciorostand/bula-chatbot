package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class QueryRewriter implements QueryTransformer {

    private final CompressionQueryTransformer compressionQueryTransformer;
    private final LegalReferences legalReferences;

    @Override
    public Query transform(Query query) {
        Query compressed = compressionQueryTransformer.transform(query);
        String candidate = firstLine(compressed.text());

        if (isUsable(candidate, query.text())) {
            return query.mutate().text(candidate).build();
        }

        String fallback = contextualFallback(query);

        return query.mutate().text(fallback).build();
    }

    private String firstLine(String text) {
        if (text == null) {
            return "";
        }

        return text.lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .findFirst()
                .orElse("");
    }

    private boolean isUsable(String candidate, String original) {
        if (candidate.length() < 15 || candidate.length() > 300) {
            return false;
        }

        if (candidate.endsWith(":")) {
            return false;
        }

        return preservesIdentifiers(candidate, original);
    }

    private boolean preservesIdentifiers(String candidate, String original) {
        String compactCandidate = candidate.toLowerCase(Locale.ROOT).replaceAll("[\\s.]", "");

        boolean keepsDocuments = legalReferences.documentNumbers(original).stream()
                .allMatch(compactCandidate::contains);
        boolean keepsArticles = legalReferences.articleNumbers(candidate)
                .containsAll(legalReferences.articleNumbers(original));

        return keepsDocuments && keepsArticles;
    }

    private String contextualFallback(Query query) {
        String current = query.text().trim();

        if (!isFollowUp(current)) {
            return current;
        }

        List<Message> history = query.history();

        for (int i = history.size() - 1; i >= 0; i--) {
            Message message = history.get(i);

            if (isPreviousQuestion(message, current)) {
                return message.getText().trim() + " " + current;
            }
        }

        return current;
    }

    private boolean isPreviousQuestion(Message message, String current) {
        if (message.getMessageType() != MessageType.USER || message.getText() == null) {
            return false;
        }

        String text = message.getText().trim();

        return !text.isBlank() && !text.equals(current);
    }

    private boolean isFollowUp(String text) {
        return text.split("\\s+").length <= 5;
    }

}
