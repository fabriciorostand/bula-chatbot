package com.chatbot.bula.evals;

import io.opentelemetry.api.trace.SpanContext;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

public class Langfuse {

    private static final String DATASET = "fut-rag";
    private static final Path DOT_ENV = Path.of("..", "..", ".env");

    private final Properties dotEnv = new Properties();
    private final String baseUrl;
    private final String authorization;
    private final RestClient restClient;

    public Langfuse() throws IOException {
        try (Reader reader = Files.newBufferedReader(DOT_ENV)) {
            dotEnv.load(reader);
        }

        this.baseUrl = setting("LANGFUSE_BASE_URL");
        this.authorization = basicAuth(setting("LANGFUSE_PUBLIC_KEY"), setting("LANGFUSE_SECRET_KEY"));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl + "/api/public")
                .defaultHeader(HttpHeaders.AUTHORIZATION, authorization)
                .build();
    }

    public List<String> tracingArguments() {
        return List.of(
                "--management.opentelemetry.tracing.export.otlp.endpoint=" + baseUrl + "/api/public/otel/v1/traces",
                "--management.opentelemetry.tracing.export.otlp.headers.Authorization=" + authorization,
                "--management.opentelemetry.tracing.export.otlp.headers.x-langfuse-ingestion-version=4"
        );
    }

    public String publishDataset(List<EvalCase> cases) {
        Dataset dataset = restClient.post()
                .uri("/v2/datasets")
                .body(Map.of("name", DATASET, "description", "Perguntas do evals/datasets/questions.json"))
                .retrieve()
                .body(Dataset.class);

        cases.forEach(this::publishItem);

        return dataset.id();
    }

    public void score(SpanContext span, EvalResult result) {
        send(List.of(
                Score.ofItem(span, "aprovada", result.passed() ? 1 : 0, "BOOLEAN", rejection(result)),
                Score.ofItem(span, "fontes", result.sourceRecall(), "NUMERIC", missing(result.missingSources())),
                Score.ofItem(span, "termos", result.termCoverage(), "NUMERIC", missing(result.missingTerms()))
        ));
    }

    public void scoreRun(EvalExperiment experiment, EvalSummary summary) {
        String comment = summary.passedAnswers() + "/" + summary.answers() + " respostas aprovadas";

        send(List.of(
                Score.ofRun(experiment, "taxa-aprovacao", summary.passRate(), comment),
                Score.ofRun(experiment, "media-fontes", summary.sourceRecall(), null),
                Score.ofRun(experiment, "media-termos", summary.termCoverage(), null)
        ));
    }

    private void publishItem(EvalCase evalCase) {
        DatasetItem item = new DatasetItem(evalCase.id(), DATASET, evalCase.input(), evalCase.expectedOutput(), evalCase.metadata());

        restClient.post()
                .uri("/dataset-items")
                .body(item)
                .retrieve()
                .toBodilessEntity();
    }

    private void send(List<Score> scores) {
        restClient.post()
                .uri("/scores")
                .body(scores)
                .retrieve()
                .toBodilessEntity();
    }

    private String rejection(EvalResult result) {
        List<String> reasons = new ArrayList<>();

        if (!result.forbiddenFound().isEmpty()) {
            reasons.add("Termos proibidos: " + String.join(", ", result.forbiddenFound()));
        }

        if (result.missesRevocationWarning()) {
            reasons.add("Não avisou que a norma foi revogada");
        }

        if (result.missesAbstention()) {
            reasons.add("Não avisou que a informação não está na base");
        }

        if (reasons.isEmpty()) {
            return null;
        }

        return String.join(" | ", reasons);
    }

    private String missing(List<String> items) {
        if (items.isEmpty()) {
            return null;
        }

        return "Faltando: " + String.join(", ", items);
    }

    private String basicAuth(String publicKey, String secretKey) {
        byte[] credentials = (publicKey + ":" + secretKey).getBytes(StandardCharsets.UTF_8);

        return "Basic " + Base64.getEncoder().encodeToString(credentials);
    }

    private String setting(String name) {
        String value = System.getenv().getOrDefault(name, dotEnv.getProperty(name));

        return Objects.requireNonNull(value, "Defina " + name + " no .env da raiz do projeto")
                .replace("\"", "");
    }

    private record Dataset(String id) {
    }

    private record DatasetItem(String id, String datasetName, Object input, Object expectedOutput, Object metadata) {
    }

    private record Score(String traceId, String observationId, String datasetRunId, String environment,
                         String name, double value, String dataType, String comment) {

        static Score ofItem(SpanContext span, String name, double value, String dataType, String comment) {
            return new Score(span.getTraceId(), span.getSpanId(), null, "eval", name, value, dataType, comment);
        }

        static Score ofRun(EvalExperiment experiment, String name, double value, String comment) {
            return new Score(null, null, experiment.id(), "eval", name, value, "NUMERIC", comment);
        }

    }

}
