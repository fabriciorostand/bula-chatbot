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
        String sources = documents.stream()
                .map(this::format)
                .collect(Collectors.joining("\n"));

        return sources + revokedWarning(documents);
    }

    private String format(Document document) {
        String documentName = legalReferences.documentName(document);
        String status = legalReferences.status(document);

        if (status.isBlank()) {
            return "[documento: " + documentName + "] " + document.getText();
        }

        return "[documento: " + documentName + ", status: " + status + "] " + document.getText();
    }

    private String revokedWarning(List<Document> documents) {
        List<String> revoked = documents.stream()
                .filter(document -> "Revogada".equalsIgnoreCase(legalReferences.status(document)))
                .map(legalReferences::documentName)
                .distinct()
                .toList();

        if (revoked.isEmpty()) {
            return "";
        }

        return "\nATENÇÃO: documentos do contexto com status Revogada: " + String.join(", ", revoked)
                + ". Comece a resposta destacando essa revogação e não os apresente como regras vigentes.";
    }

}