package com.chatbot.bula.rag;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record LegalCitation(

        String article,
        String paragraph,
        String clause,
        String subclause,
        String scope

) {

    public boolean citesWholeArticle() {
        return paragraph == null && clause == null && subclause == null;
    }

    public Map<String, Object> provision() {
        if (subclause != null) {
            return Map.of("alinea", Map.of(parentOf(paragraph, clause), List.of(subclause)));
        }

        if (clause != null) {
            return Map.of("inciso", Map.of(parentOf(paragraph), List.of(clause)));
        }

        if (paragraph != null) {
            return Map.of("paragrafo", List.of(paragraph));
        }

        return Map.of();
    }

    private String parentOf(String... levels) {
        String parent = Stream.of(levels)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(", "));

        return parent.isEmpty() ? "caput" : parent;
    }

}
