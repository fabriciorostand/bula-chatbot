package com.chatbot.bula.rag;

import com.chatbot.bula.configs.RetrievalProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class CitedProvisions {

    private static final String PASSAGES_WITH_PROVISION = """
            SELECT id, content, metadata
            FROM vector_store
            WHERE metadata->>'documento' = ?
              AND metadata->>'artigo' = ?
              AND metadata::jsonb @> ?::jsonb
            ORDER BY (metadata->>'chunk')::int
            """;

    private static final TypeReference<Map<String, Object>> METADATA = new TypeReference<>() {};

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final DocumentCatalog documentCatalog;
    private final RetrievalProperties properties;

    public List<Document> find(LegalCitation citation, String query) {
        List<String> documentNames = documentsOf(citation);

        if (citation.citesWholeArticle()) {
            return passagesOfArticle(citation, documentNames, query);
        }

        String provision = jsonMapper.writeValueAsString(provisionOf(citation));

        return documentNames.stream()
                .flatMap(documentName -> passagesWithProvision(documentName, citation.article(), provision).stream())
                .toList();
    }

    private List<String> documentsOf(LegalCitation citation) {
        List<String> mentioned = documentCatalog.mentionedIn(citation.scope());

        return mentioned.isEmpty() ? documentCatalog.all() : mentioned;
    }

    private List<Document> passagesOfArticle(LegalCitation citation, List<String> documentNames, String query) {
        FilterExpressionBuilder filter = new FilterExpressionBuilder();

        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(properties.totalLimit())
                .filterExpression(filter.and(
                        filter.in("documento", documentNames.toArray()),
                        filter.eq("artigo", citation.article())
                ).build())
                .build();

        return vectorStore.similaritySearch(request);
    }

    private List<Document> passagesWithProvision(String documentName, String article, String provision) {
        return jdbcTemplate.query(PASSAGES_WITH_PROVISION, this::passage, documentName, article, provision);
    }

    private Map<String, Object> provisionOf(LegalCitation citation) {
        if (citation.subclause() != null) {
            return Map.of("alinea", Map.of(parentOf(citation.paragraph(), citation.clause()), List.of(citation.subclause())));
        }

        if (citation.clause() != null) {
            return Map.of("inciso", Map.of(parentOf(citation.paragraph()), List.of(citation.clause())));
        }

        return Map.of("paragrafo", List.of(citation.paragraph()));
    }

    private String parentOf(String... levels) {
        String parent = Stream.of(levels)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(", "));

        return parent.isEmpty() ? "caput" : parent;
    }

    private Document passage(ResultSet row, int number) throws SQLException {
        return Document.builder()
                .id(row.getString("id"))
                .text(row.getString("content"))
                .metadata(jsonMapper.readValue(row.getString("metadata"), METADATA))
                .build();
    }

}
