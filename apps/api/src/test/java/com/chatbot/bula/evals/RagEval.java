package com.chatbot.bula.evals;

import com.chatbot.bula.FutApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

@Testcontainers
class RagEval {

    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(EvalDatabase.PGVECTOR);

    private final JsonMapper jsonMapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();
    private final EvalDatabase database = new EvalDatabase(POSTGRES);
    private final Langfuse langfuse;

    RagEval() throws IOException {
        this.langfuse = new Langfuse();
    }

    @Test
    void evaluate() throws Exception {
        EvalMatrix matrix = read(System.getProperty("eval.matrix", "evals/matrix.json"), new TypeReference<>() {});
        List<EvalCase> cases = read("evals/datasets/questions.json", new TypeReference<>() {});
        List<EvalConfig> configs = matrix.configs();
        String datasetId = langfuse.publishDataset(cases);

        String execution = LocalDateTime.now().format(FOLDER);
        Path directory = Path.of("target", "evals", execution);
        List<EvalReport> reports = new ArrayList<>();

        for (EvalConfig config : configs) {
            List<EvalExperiment> experiments = experimentsOf(execution, config, matrix.repetitions(), datasetId);
            EvalReport report = runConfig(config, cases, experiments);

            experiments.forEach(experiment -> langfuse.scoreRun(experiment, report.summary().ofRepetition(experiment.repetition())));
            report.write(directory);
            reports.add(report);
            new EvalRanking(reports).write(directory);

            System.out.println("[" + reports.size() + "/" + configs.size() + "] " + config.name() + " → " + report.headline());
        }

        System.out.println("Ranking: " + directory.resolve("ranking.md").toAbsolutePath());
    }

    private List<EvalExperiment> experimentsOf(String execution, EvalConfig config, int repetitions, String datasetId) {
        return IntStream.rangeClosed(1, repetitions)
                .mapToObj(repetition -> new EvalExperiment(execution, config, repetition, datasetId))
                .toList();
    }

    private EvalReport runConfig(EvalConfig config, List<EvalCase> cases, List<EvalExperiment> experiments) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(parallelism());

        try (ConfigurableApplicationContext context = start(config)) {
            database.loadVectorStore(context);

            EvalRunner runner = new EvalRunner(context, langfuse);
            runner.warmUp(cases.get(0));

            Instant start = Instant.now();
            List<Future<EvalResult>> answers = new ArrayList<>();

            for (EvalCase evalCase : cases) {
                for (EvalExperiment experiment : experiments) {
                    answers.add(executor.submit(() -> runner.run(evalCase, experiment)));
                }
            }

            List<EvalResult> results = collect(answers);

            return new EvalReport(config, results, Duration.between(start, Instant.now()));
        } finally {
            executor.shutdown();
        }
    }

    private List<EvalResult> collect(List<Future<EvalResult>> answers) throws Exception {
        List<EvalResult> results = new ArrayList<>();

        for (Future<EvalResult> answer : answers) {
            results.add(answer.get());
        }

        return results;
    }

    private int parallelism() {
        return Integer.parseInt(System.getProperty("eval.parallelism", "1"));
    }

    private ConfigurableApplicationContext start(EvalConfig config) {
        List<String> arguments = new ArrayList<>(config.arguments());
        arguments.addAll(database.connectionArguments());
        arguments.addAll(langfuse.tracingArguments());
        arguments.add("--server.port=0");

        return new SpringApplicationBuilder(FutApplication.class)
                .web(WebApplicationType.SERVLET)
                .profiles("eval")
                .run(arguments.toArray(String[]::new));
    }

    private <T> T read(String path, TypeReference<T> type) throws IOException {
        try (InputStream content = new ClassPathResource(path).getInputStream()) {
            return jsonMapper.readValue(content, type);
        }
    }

}
