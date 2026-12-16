package com.chatbot.bula.evals;

import com.chatbot.bula.FutApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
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

class RagEval {

    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void evaluate() throws Exception {
        EvalMatrix matrix = read(System.getProperty("eval.matrix", "evals/matrix.json"), new TypeReference<>() {});
        List<EvalCase> cases = read("evals/questions.json", new TypeReference<>() {});
        List<EvalConfig> configs = matrix.configs();

        Path directory = Path.of("target", "evals", LocalDateTime.now().format(FOLDER));
        List<EvalReport> reports = new ArrayList<>();

        for (EvalConfig config : configs) {
            EvalReport report = runConfig(config, cases, matrix.repetitions());

            report.write(directory);
            reports.add(report);
            new EvalRanking(reports).write(directory);

            System.out.println("[" + reports.size() + "/" + configs.size() + "] " + config.name() + " → " + report.headline());
        }

        System.out.println("Ranking: " + directory.resolve("ranking.md").toAbsolutePath());
    }

    private EvalReport runConfig(EvalConfig config, List<EvalCase> cases, int repetitions) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(parallelism());

        try (ConfigurableApplicationContext context = start(config)) {
            EvalRunner runner = new EvalRunner(context);
            runner.run(cases.get(0), 0);

            Instant start = Instant.now();
            List<Future<EvalResult>> answers = new ArrayList<>();

            for (EvalCase evalCase : cases) {
                for (int repetition = 1; repetition <= repetitions; repetition++) {
                    int current = repetition;
                    answers.add(executor.submit(() -> runner.run(evalCase, current)));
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
        return new SpringApplicationBuilder(FutApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("eval")
                .run(config.arguments());
    }

    private <T> T read(String path, TypeReference<T> type) throws IOException {
        try (InputStream content = new ClassPathResource(path).getInputStream()) {
            return jsonMapper.readValue(content, type);
        }
    }

}
