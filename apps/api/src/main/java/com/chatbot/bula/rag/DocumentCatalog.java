package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class DocumentCatalog {

    private static final String DOCUMENT_NAMES = """
            SELECT DISTINCT metadata->>'documento'
            FROM vector_store
            WHERE metadata->>'documento' IS NOT NULL
            ORDER BY 1
            """;

    private static final String DOCUMENT_NAMES_IN_FORCE = """
            SELECT DISTINCT metadata->>'documento'
            FROM vector_store
            WHERE metadata->>'documento' IS NOT NULL
              AND metadata->>'status' <> 'Revogada'
            ORDER BY 1
            """;

    private static final String SUCCESSORS = """
            SELECT DISTINCT metadata->>'revogada_por'
            FROM vector_store
            WHERE metadata->>'documento' = ANY (?)
              AND metadata->>'revogada_por' <> ''
            ORDER BY 1
            """;

    private final JdbcTemplate jdbcTemplate;
    private final LegalReferences legalReferences;

    public List<String> all() {
        return jdbcTemplate.queryForList(DOCUMENT_NAMES, String.class);
    }

    public List<String> inForce() {
        return jdbcTemplate.queryForList(DOCUMENT_NAMES_IN_FORCE, String.class);
    }

    public List<String> withSuccessors(List<String> documentNames) {
        List<String> successors = jdbcTemplate.queryForList(SUCCESSORS, String.class, (Object) documentNames.toArray(String[]::new));

        return Stream.concat(documentNames.stream(), successors.stream())
                .distinct()
                .toList();
    }

    public List<String> named(List<String> norms) {
        Set<String> numbers = norms.stream()
                .map(this::numberOf)
                .collect(Collectors.toSet());

        return all().stream()
                .filter(name -> numbers.contains(numberOf(name)))
                .toList();
    }

    public List<String> mentionedIn(String text) {
        Set<String> numbers = legalReferences.documentNumbers(text);

        return all().stream()
                .filter(name -> legalReferences.documentNumbers(name).stream().anyMatch(numbers::contains))
                .toList();
    }

    private String numberOf(String norm) {
        return norm.split("/")[0]
                .replaceAll("\\D", "");
    }

}
