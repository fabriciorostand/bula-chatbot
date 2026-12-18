package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class SourceFormatter implements Function<List<Document>, String> {

    private final LegalReferences legalReferences;

    @Override
    public String apply(List<Document> documents) {
        Map<Document, List<Document>> updatesByPassage = updatesByPassage(documents);
        Set<Document> joinedUpdates = updatesByPassage.values()
                .stream()
                .flatMap(List::stream)
                .collect(Collectors.toSet());

        return documents.stream()
                .filter(document -> !joinedUpdates.contains(document))
                .map(document -> format(document, updatesByPassage.getOrDefault(document, List.of())))
                .collect(Collectors.joining("\n\n"));
    }

    private Map<Document, List<Document>> updatesByPassage(List<Document> documents) {
        return documents.stream()
                .filter(legalReferences::updatesValue)
                .flatMap(update -> passageUpdatedBy(update, documents).map(passage -> Map.entry(passage, update)).stream())
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    private Optional<Document> passageUpdatedBy(Document update, List<Document> documents) {
        return documents.stream()
                .filter(passage -> legalReferences.isUpdatedBy(passage, update))
                .findFirst()
                .or(() -> passageCitingUpdated(update, documents));
    }

    private Optional<Document> passageCitingUpdated(Document update, List<Document> documents) {
        return documents.stream()
                .filter(passage -> legalReferences.citesProvisionUpdatedBy(passage, update))
                .findFirst();
    }

    private String format(Document document, List<Document> updates) {
        return "Fonte: " + legalReferences.documentName(document)
                + " (" + legalReferences.status(document) + ")\n"
                + document.getText()
                + updates.stream()
                        .map(this::formatUpdate)
                        .collect(Collectors.joining());
    }

    private String formatUpdate(Document update) {
        return "\nValor atualizado pelo " + legalReferences.citation(update)
                + " (" + legalReferences.status(update) + "): "
                + update.getText();
    }

}
