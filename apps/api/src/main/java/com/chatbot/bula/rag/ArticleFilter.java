package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ArticleFilter implements DocumentPostProcessor {

    private final LegalReferences legalReferences;

    @Override
    public List<Document> process(Query query, List<Document> documents) {
        if (documents.size() < 3 || !legalReferences.hasArticleReference(query.text())) {
            return documents;
        }

        List<Document> dominant = findDominantArticle(documents);

        if (dominant.size() < 3 || dominant.size() * 2 < documents.size()) {
            return documents;
        }

        List<Document> filtered = new ArrayList<>(dominant);
        filtered.sort(byPosition());
        filtered.addAll(withoutArticle(documents));

        return filtered;
    }

    private List<Document> findDominantArticle(List<Document> documents) {
        Map<String, List<Document>> groups = documents.stream()
                .filter(document -> !legalReferences.article(document).isBlank())
                .collect(Collectors.groupingBy(this::articleKey));

        List<Document> dominant = List.of();

        for (List<Document> group : groups.values()) {
            if (isBetter(group, dominant, documents)) {
                dominant = group;
            }
        }

        return dominant;
    }

    private boolean isBetter(List<Document> group, List<Document> dominant, List<Document> documents) {
        if (group.size() != dominant.size()) {
            return group.size() > dominant.size();
        }

        if (highestScore(group) != highestScore(dominant)) {
            return highestScore(group) > highestScore(dominant);
        }

        return documents.indexOf(group.get(0)) < documents.indexOf(dominant.get(0));
    }

    private List<Document> withoutArticle(List<Document> documents) {
        return documents.stream()
                .filter(document -> legalReferences.article(document).isBlank())
                .toList();
    }

    private String articleKey(Document document) {
        return legalReferences.documentName(document) + "|" + legalReferences.article(document);
    }

    private double highestScore(List<Document> group) {
        return group.stream()
                .mapToDouble(this::score)
                .max()
                .orElse(-1.0);
    }

    private double score(Document document) {
        if (document.getScore() == null) {
            return -1.0;
        }

        return document.getScore();
    }

    private Comparator<Document> byPosition() {
        return Comparator.comparing(legalReferences::documentName)
                .thenComparingInt(document -> intMetadata(document, "page"))
                .thenComparingInt(document -> intMetadata(document, "chunk"));
    }

    private int intMetadata(Document document, String key) {
        Object value = document.getMetadata().get(key);

        if (value instanceof Number number) {
            return number.intValue();
        }

        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

}
