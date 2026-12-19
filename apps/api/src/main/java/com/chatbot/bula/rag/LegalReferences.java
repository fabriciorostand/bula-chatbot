package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class LegalReferences {

    private static final List<String> PROVISION_LEVELS = List.of("paragrafo", "inciso", "alinea", "item");

    private static final Pattern DOCUMENT_NUMBER =
            Pattern.compile("\\d{1,3}(?:\\.\\d{3})+(?:/\\d{4})?|\\b\\d{2,3}/\\d{4}\\b");

    private static final Pattern DOCUMENT_MENTION = Pattern.compile(
            "(?:(?:[Ll]ei|IN|[Ii]nstru[çc][ãa]o\\s+[Nn]ormativa|[Dd]ecreto)\\s*(?:n[º°o.]*\\s*)?)?"
                    + "(" + DOCUMENT_NUMBER.pattern() + ")(?:,\\s*de\\s+\\d{4})?");

    private final CitationParser citationParser;

    public Set<String> documentNumbers(String text) {
        return DOCUMENT_NUMBER.matcher(text).results()
                .map(result -> result.group().split("/")[0].replace(".", ""))
                .collect(Collectors.toSet());
    }

    public String withoutDocuments(String text, List<String> documentNames) {
        Set<String> numbers = documentNames.stream()
                .flatMap(name -> documentNumbers(name).stream())
                .collect(Collectors.toSet());

        return DOCUMENT_MENTION.matcher(text)
                .replaceAll(mention -> numbers.containsAll(documentNumbers(mention.group(1)))
                        ? " "
                        : Matcher.quoteReplacement(mention.group()));
    }

    public String documentName(Document document) {
        return metadata(document, "documento", metadata(document, "source", ""));
    }

    public List<String> citations(List<Document> documents) {
        return documents.stream()
                .map(this::citation)
                .distinct()
                .toList();
    }

    public String citation(Document document) {
        return metadata(document, "norma", "") + " " + documentName(document) + ", " + location(document);
    }

    private String location(Document document) {
        String annex = metadata(document, "anexo", "");

        if (annex.isEmpty()) {
            return "art. " + article(document);
        }

        return "Anexo " + annex;
    }

    public String article(Document document) {
        return metadata(document, "artigo", "");
    }

    public String status(Document document) {
        return metadata(document, "status", "");
    }

    public boolean updatesValue(Document document) {
        return !updatedProvision(document).isEmpty();
    }

    public boolean isUpdatedBy(Document passage, Document update) {
        Map<String, Object> provision = updatedProvision(update);

        return documentName(passage).equals(provision.get("documento"))
                && article(passage).equals(provision.get("artigo"))
                && PROVISION_LEVELS.stream().allMatch(level -> contains(passage.getMetadata().get(level), provision.get(level)));
    }

    public boolean holdsProvision(Document passage, LegalCitation citation) {
        return contains(passage.getMetadata(), citation.provision());
    }

    public boolean citesProvisionUpdatedBy(Document passage, Document update) {
        Map<String, Object> provision = updatedProvision(update);

        return citationParser.parse(passage.getText(), documentName(passage)).stream()
                .filter(citation -> !isOwnArticle(passage, citation))
                .anyMatch(citation -> refersTo(citation, provision));
    }

    private boolean isOwnArticle(Document passage, LegalCitation citation) {
        return sameDocument(citation.scope(), documentName(passage))
                && citation.article().equals(article(passage));
    }

    private boolean refersTo(LegalCitation citation, Map<String, Object> provision) {
        return sameDocument(citation.scope(), String.valueOf(provision.get("documento")))
                && citation.article().equals(provision.get("artigo"))
                && contains(provision, citation.provision());
    }

    private boolean sameDocument(String text, String documentName) {
        Set<String> numbers = documentNumbers(documentName);

        return documentNumbers(text).stream().anyMatch(numbers::contains);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> updatedProvision(Document document) {
        return (Map<String, Object>) document.getMetadata().getOrDefault("atualiza", Map.of());
    }

    private boolean contains(Object whole, Object part) {
        if (part instanceof Map<?, ?> partMap) {
            return whole instanceof Map<?, ?> wholeMap
                    && partMap.entrySet().stream().allMatch(entry -> contains(wholeMap.get(entry.getKey()), entry.getValue()));
        }

        if (part instanceof Collection<?> partItems) {
            return whole instanceof Collection<?> wholeItems && wholeItems.containsAll(partItems);
        }

        return Objects.equals(whole, part);
    }

    private String metadata(Document document, String key, String fallback) {
        Object value = document.getMetadata().get(key);

        if (value == null) {
            return fallback;
        }

        return String.valueOf(value);
    }

}
