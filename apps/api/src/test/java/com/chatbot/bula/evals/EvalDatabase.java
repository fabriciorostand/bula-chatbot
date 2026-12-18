package com.chatbot.bula.evals;

import org.postgresql.PGConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.io.InputStream;
import java.sql.Connection;
import java.util.List;
import java.util.zip.GZIPInputStream;

public class EvalDatabase {

    public static final DockerImageName PGVECTOR = DockerImageName.parse("pgvector/pgvector:pg17")
            .asCompatibleSubstituteFor("postgres");
    private static final String VECTOR_STORE = "db/seed/vector-store.tsv.gz";
    private static final String COPY_VECTOR_STORE = "COPY vector_store (id, content, metadata, embedding) FROM STDIN";
    private static final String PROVISIONS = "db/seed/vector-store-provisions.tsv.gz";
    private static final String COPY_PROVISIONS = "COPY vector_store_provisions (id, vector_store_id, content, metadata, embedding) FROM STDIN";

    private final PostgreSQLContainer postgres;
    private boolean vectorStoreLoaded;

    public EvalDatabase(PostgreSQLContainer postgres) {
        this.postgres = postgres;
    }

    public List<String> connectionArguments() {
        return List.of(
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword()
        );
    }

    public void loadVectorStore(ApplicationContext context) throws Exception {
        if (vectorStoreLoaded) {
            return;
        }

        try (Connection connection = context.getBean(DataSource.class).getConnection()) {
            copy(connection, COPY_VECTOR_STORE, VECTOR_STORE);
            copy(connection, COPY_PROVISIONS, PROVISIONS);
        }

        vectorStoreLoaded = true;
    }

    private void copy(Connection connection, String command, String seed) throws Exception {
        try (InputStream rows = new GZIPInputStream(new ClassPathResource(seed).getInputStream())) {
            connection.unwrap(PGConnection.class)
                    .getCopyAPI()
                    .copyIn(command, rows);
        }
    }

}
