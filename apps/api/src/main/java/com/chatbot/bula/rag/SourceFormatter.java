package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class SourceFormatter implements Function<List<Document>, String> {

    private final LegalReferences legalReferences;

    @Override
    public String apply(List<Document> documents) {
        return documents.stream()
                .map(this::format)
                .collect(Collectors.joining("\n\n"));
    }

    private String format(Document document) {
        return "Fonte: " + legalReferences.documentName(document)
                + " (" + legalReferences.status(document) + ")\n"
                + document.getText();
    }

}
