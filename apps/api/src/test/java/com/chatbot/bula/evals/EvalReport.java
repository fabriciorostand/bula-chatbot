package com.chatbot.bula.evals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import static com.chatbot.bula.evals.EvalSummary.percent;

public class EvalReport {

    private final EvalConfig config;
    private final EvalSummary summary;
    private final Duration duration;

    public EvalReport(EvalConfig config, List<EvalResult> results, Duration duration) {
        this.config = config;
        this.summary = new EvalSummary(results);
        this.duration = duration;
    }

    public EvalConfig config() {
        return config;
    }

    public Duration duration() {
        return duration;
    }

    public EvalSummary summary() {
        return summary;
    }

    public String headline() {
        return "Aprovação: " + percent(summary.passRate())
                + " (" + summary.passedAnswers() + "/" + summary.answers() + " respostas)"
                + " | Sempre aprovadas: " + summary.consistentQuestions() + "/" + summary.questionIds().size()
                + " | Fontes: " + percent(summary.sourceRecall())
                + " | Termos: " + percent(summary.termCoverage())
                + " | Tempo médio: " + seconds(summary.averageSeconds())
                + " | Duração: " + duration.toSeconds() + "s";
    }

    public Path write(Path directory) throws IOException {
        Path file = directory.resolve(config.fileName() + ".md");

        Files.createDirectories(directory);
        Files.writeString(file, render(), StandardCharsets.UTF_8);

        return file;
    }

    private String render() {
        StringBuilder report = new StringBuilder();

        report.append("# ").append(config.name()).append("\n\n");
        report.append(properties());
        report.append("- ").append(headline()).append("\n\n");
        report.append(byType());
        report.append(byQuestion());

        for (String id : summary.questionIds()) {
            report.append(details(summary.ofQuestion(id)));
        }

        return report.toString();
    }

    private String properties() {
        StringBuilder section = new StringBuilder("- Modelo: `" + config.model() + "`\n");

        config.properties()
                .forEach((property, value) -> section.append("- `").append(property).append("=").append(value).append("`\n"));

        return section.toString();
    }

    private String byType() {
        StringBuilder section = new StringBuilder("## Por tipo\n\n| Tipo | Aprovação | Fontes | Termos |\n|---|---|---|---|\n");

        for (String type : summary.types()) {
            EvalSummary ofType = summary.ofType(type);

            section.append("| ").append(type)
                    .append(" | ").append(percent(ofType.passRate()))
                    .append(" | ").append(percent(ofType.sourceRecall()))
                    .append(" | ").append(percent(ofType.termCoverage()))
                    .append(" |\n");
        }

        return section.append("\n").toString();
    }

    private String byQuestion() {
        StringBuilder section = new StringBuilder("## Perguntas\n\n| Id | Tipo | Aprovadas | Fontes | Termos | Tempo médio |\n|---|---|---|---|---|---|\n");

        for (String id : summary.questionIds()) {
            EvalSummary ofQuestion = summary.ofQuestion(id);

            section.append("| ").append(id)
                    .append(" | ").append(ofQuestion.types().get(0))
                    .append(" | ").append(ofQuestion.passedAnswers()).append("/").append(ofQuestion.answers())
                    .append(" | ").append(percent(ofQuestion.sourceRecall()))
                    .append(" | ").append(percent(ofQuestion.termCoverage()))
                    .append(" | ").append(seconds(ofQuestion.averageSeconds()))
                    .append(" |\n");
        }

        return section.append("\n").toString();
    }

    private String details(EvalSummary ofQuestion) {
        EvalCase evalCase = ofQuestion.results().get(0).evalCase();
        StringBuilder section = new StringBuilder("## " + evalCase.id() + "\n\n**Pergunta:** " + evalCase.question() + "\n\n");

        for (EvalResult result : ofQuestion.results()) {
            section.append(repetition(result));
        }

        return section.toString();
    }

    private String repetition(EvalResult result) {
        return "### Rodada " + result.repetition() + " — " + (result.passed() ? "aprovada" : "**reprovada**") + "\n\n"
                + "**Fontes faltando:** " + listOrDash(result.missingSources()) + "\n\n"
                + "**Termos faltando:** " + listOrDash(result.missingTerms()) + "\n\n"
                + "**Termos proibidos encontrados:** " + listOrDash(result.forbiddenFound()) + "\n\n"
                + "**Trechos recuperados:** " + listOrDash(result.retrievedSources()) + "\n\n"
                + "**Resposta:**\n\n" + quote(result.answer()) + "\n\n";
    }

    private String listOrDash(List<String> items) {
        if (items.isEmpty()) {
            return "—";
        }

        return String.join(", ", items);
    }

    private String quote(String text) {
        return "> " + text.replace("\n", "\n> ");
    }

    private String seconds(double value) {
        return String.format(Locale.ROOT, "%.1fs", value);
    }

}
