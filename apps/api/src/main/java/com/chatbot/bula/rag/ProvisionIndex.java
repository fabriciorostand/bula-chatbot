package com.chatbot.bula.rag;

import com.pgvector.PGvector;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.observation.DefaultVectorStoreObservationConvention;
import org.springframework.ai.vectorstore.observation.VectorStoreObservationContext;
import org.springframework.ai.vectorstore.observation.VectorStoreObservationDocumentation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ProvisionIndex {

    private static final double MIN_SIMILARITY = 0.45;

    private static final String CHUNKS_BY_BEST_PROVISION = """
            WITH question AS (SELECT ?::vector AS embedding)
            SELECT id, content, metadata, score
            FROM (
                SELECT DISTINCT ON (chunk.id) chunk.id, chunk.content, chunk.metadata,
                       1 - (provision.embedding <=> question.embedding) AS score
                FROM vector_store_provisions provision
                JOIN vector_store chunk ON chunk.id = provision.vector_store_id
                CROSS JOIN question
                WHERE chunk.metadata->>'documento' = ANY (?)
                ORDER BY chunk.id, score DESC
            ) best_provision
            WHERE score >= ?
            ORDER BY score DESC
            LIMIT ?
            """;

    private static final DefaultVectorStoreObservationConvention OBSERVATION_CONVENTION = new DefaultVectorStoreObservationConvention();

    private static final TypeReference<Map<String, Object>> METADATA = new TypeReference<>() {};

    private final EmbeddingModel embeddingModel;
    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final ObservationRegistry observationRegistry;

    public List<Document> search(String query, List<String> documentNames, int limit) {
        VectorStoreObservationContext search = VectorStoreObservationContext.builder("pg_vector", VectorStoreObservationContext.Operation.QUERY)
                .collectionName("vector_store_provisions")
                .queryRequest(requestOf(query, limit))
                .build();

        return VectorStoreObservationDocumentation.AI_VECTOR_STORE
                .observation(null, OBSERVATION_CONVENTION, () -> search, observationRegistry)
                .observe(() -> chunksOf(search, documentNames, limit));
    }

    private List<Document> chunksOf(VectorStoreObservationContext search, List<String> documentNames, int limit) {
        PGvector embedding = new PGvector(embeddingModel.embed(search.getQueryRequest().getQuery()));

        List<Document> chunks = jdbcTemplate.query(CHUNKS_BY_BEST_PROVISION, this::chunk,
                embedding, documentNames.toArray(String[]::new), MIN_SIMILARITY, limit);
        search.setQueryResponse(chunks);

        return chunks;
    }

    private SearchRequest requestOf(String query, int limit) {
        return SearchRequest.builder()
                .query(query)
                .topK(limit)
                .similarityThreshold(MIN_SIMILARITY)
                .build();
    }

    private Document chunk(ResultSet row, int number) throws SQLException {
        return Document.builder()
                .id(row.getString("id"))
                .text(row.getString("content"))
                .metadata(jsonMapper.readValue(row.getString("metadata"), METADATA))
                .score(row.getDouble("score"))
                .build();
    }

}
