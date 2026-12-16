package com.chatbot.bula.evals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.chatbot.bula.evals.EvalSummary.percent;

public class EvalRanking {

    private final List<EvalReport> reports;

    public EvalRanking(List<EvalReport> reports) {
        this.reports = reports.stream()
                .sorted(byPerformance())
                .toList();
    }

    public Path write(Path directory) throws IOException {
        Path file = directory.resolve("ranking.md");

        Files.createDirectories(directory);
        Files.writeString(file, render(), StandardCharsets.UTF_8);

        return file;
    }

    private String render() {
        List<String> types = reports.get(0).summary().types();
        StringBuilder ranking = new StringBuilder("# Ranking das configurações\n\n");

        ranking.append("| # | Configuração | Aprovação | Sempre aprovadas | ");
        types.forEach(type -> ranking.append(type).append(" | "));
        ranking.append("Fontes | Termos | Tempo médio | Duração |\n|---|---|---|---|");
        types.forEach(type -> ranking.append("---|"));
        ranking.append("---|---|---|---|\n");

        for (int position = 0; position < reports.size(); position++) {
            ranking.append(row(position + 1, reports.get(position), types));
        }

        return ranking.toString();
    }

    private String row(int position, EvalReport report, List<String> types) {
        EvalSummary summary = report.summary();
        StringBuilder row = new StringBuilder();

        row.append("| ").append(position)
                .append(" | [").append(report.config().name()).append("](").append(report.config().fileName()).append(".md)")
                .append(" | ").append(percent(summary.passRate()))
                .append(" | ").append(summary.consistentQuestions()).append("/").append(summary.questionIds().size())
                .append(" | ");

        types.forEach(type -> row.append(percent(summary.ofType(type).passRate())).append(" | "));

        return row.append(percent(summary.sourceRecall()))
                .append(" | ").append(percent(summary.termCoverage()))
                .append(" | ").append(String.format(Locale.ROOT, "%.1fs", summary.averageSeconds()))
                .append(" | ").append(report.duration().toSeconds()).append("s")
                .append(" |\n")
                .toString();
    }

    private Comparator<EvalReport> byPerformance() {
        Comparator<EvalReport> byPassRate = Comparator.comparingDouble(report -> report.summary().passRate());
        Comparator<EvalReport> byTerms = Comparator.comparingDouble(report -> report.summary().termCoverage());
        Comparator<EvalReport> bySources = Comparator.comparingDouble(report -> report.summary().sourceRecall());

        return byPassRate.thenComparing(byTerms)
                .thenComparing(bySources)
                .reversed();
    }

}
