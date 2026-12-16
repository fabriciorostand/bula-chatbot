package com.chatbot.bula.rag;

import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class LegalReferences {

    private static final Pattern ARTICLE =
            Pattern.compile("(?i)\\b(?:artigo|art\\.?[º°o]?)\\s*(\\d+)");

    private static final Pattern DOCUMENT_NUMBER =
            Pattern.compile("\\d{1,3}(?:\\.\\d{3})+(?:/\\d{4})?|\\b\\d{2,3}/\\d{4}\\b");

    public boolean hasArticleReference(String text) {
        return ARTICLE.matcher(text).find();
    }

    public Set<String> articleNumbers(String text) {
        return ARTICLE.matcher(text).results()
                .map(result -> result.group(1))
                .collect(Collectors.toSet());
    }

    public Set<String> documentNumbers(String text) {
        return DOCUMENT_NUMBER.matcher(text).results()
                .map(result -> result.group().split("/")[0].replace(".", ""))
                .collect(Collectors.toSet());
    }

    public String documentName(Document document) {
        return metadata(document, "documento", metadata(document, "source", ""));
    }

    public String article(Document document) {
        return metadata(document, "artigo", "");
    }

    public String status(Document document) {
        return metadata(document, "status", "");
    }

    private String metadata(Document document, String key, String fallback) {
        Object value = document.getMetadata().get(key);

        if (value == null) {
            return fallback;
        }

        return String.valueOf(value);
    }

}
