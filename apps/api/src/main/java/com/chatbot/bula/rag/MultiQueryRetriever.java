package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class MultiQueryRetriever implements DocumentRetriever {

    private final VectorStore vectorStore;
    private final ChatClient transformerChatClient;
    private final PromptTemplate queryExpansionTemplate;
    private final LegalReferences legalReferences;

    @Override
    public List<Document> retrieve(Query query) {
        int totalLimit = 12;
        int perQuery = 8;

        if (legalReferences.hasArticleReference(query.text())) {
            totalLimit = 6;
            perQuery = 6;
        }

        List<String> queries = expandQueries(query.text());
        Map<String, Document> best = new LinkedHashMap<>();

        for (String searchQuery : queries) {
            for (Document document : search(searchQuery, perQuery)) {
                keepBest(best, document);
            }
        }

        return best.values().stream()
                .sorted(Comparator.comparingDouble(this::score).reversed())
                .limit(totalLimit)
                .toList();
    }

    private List<String> expandQueries(String query) {
        List<String> queries = new ArrayList<>();
        queries.add(query);

        Set<String> seen = new HashSet<>();
        seen.add(normalize(query));

        for (String candidate : askAlternatives(query)) {
            if (queries.size() == 4) {
                break;
            }

            if (!seen.add(normalize(candidate))) {
                continue;
            }

            if (isComplementary(candidate, query, queries)) {
                queries.add(candidate);
            }
        }

        return queries;
    }

    private List<String> askAlternatives(String query) {
        try {
            String expansion = transformerChatClient.prompt()
                    .user(queryExpansionTemplate.render(Map.of("query", query)))
                    .call()
                    .content();

            if (expansion == null) {
                return List.of();
            }

            return expansion.lines()
                    .map(String::trim)
                    .filter(candidate -> candidate.length() >= 10 && candidate.length() <= 200)
                    .toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private List<Document> search(String query, int topK) {
        return vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold(0.45)
                .build());
    }

    private void keepBest(Map<String, Document> best, Document document) {
        Document current = best.get(document.getId());

        if (current == null || score(document) > score(current)) {
            best.put(document.getId(), document);
        }
    }

    private double score(Document document) {
        if (document.getScore() == null) {
            return -1.0;
        }

        return document.getScore();
    }

    private boolean isComplementary(String candidate, String original, List<String> queries) {
        if (addsNewIdentifiers(candidate, original)) {
            return false;
        }

        return !resemblesAny(candidate, queries);
    }

    private boolean addsNewIdentifiers(String candidate, String original) {
        boolean newDocuments = !legalReferences.documentNumbers(original)
                .containsAll(legalReferences.documentNumbers(candidate));
        boolean newArticles = !legalReferences.articleNumbers(original)
                .containsAll(legalReferences.articleNumbers(candidate));

        return newDocuments || newArticles;
    }

    private boolean resemblesAny(String candidate, List<String> queries) {
        return queries.stream().anyMatch(query -> jaccard(query, candidate) > 0.7);
    }

    private double jaccard(String a, String b) {
        Set<String> tokensA = tokens(a);
        Set<String> tokensB = tokens(b);

        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);

        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);

        if (union.isEmpty()) {
            return 0.0;
        }

        return (double) intersection.size() / union.size();
    }

    private Set<String> tokens(String text) {
        return Arrays.stream(normalize(text).split(" "))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toSet());
    }

    private String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

}
