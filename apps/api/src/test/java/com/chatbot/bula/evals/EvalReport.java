package com.chatbot.bula.evals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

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
        report.append(byGroup("Categoria", EvalCase::category));
        report.append(byGroup("Intenção", EvalCase::intent));
        report.append(byFlag());
        report.append(byVariant());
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

    private String byGroup(String title, Function<EvalCase, String> grouping) {
        Map<String, EvalSummary> groups = new LinkedHashMap<>();

        summary.groups(grouping)
                .forEach(group -> groups.put(group, summary.matching(evalCase -> grouping.apply(evalCase).equals(group))));

        return table(title, groups);
    }

    private String byFlag() {
        Map<String, EvalSummary> flags = new LinkedHashMap<>();

        flags.put("revogada", summary.matching(evalCase -> evalCase.flags().isRevoked()));
        flags.put("ambígua", summary.matching(evalCase -> evalCase.flags().isAmbiguous()));
        flags.put("várias fontes", summary.matching(EvalCase::multiSource));
        flags.put("abstenção", summary.matching(evalCase -> evalCase.flags().expectsAbstention()));
        flags.put("coloquial", summary.matching(evalCase -> evalCase.flags().isColloquial()));

        return table("Flag", flags) + unexpectedAbstentions();
    }

    private String byVariant() {
        List<EvalCase> variants = summary.questionIds()
                .stream()
                .map(id -> summary.ofQuestion(id).results().get(0).evalCase())
                .filter(EvalCase::isVariant)
                .toList();

        if (variants.isEmpty()) {
            return "";
        }

        StringBuilder section = new StringBuilder("## Variações\n\n| Variação | Original | Aprovadas | Aprovadas na original | Fontes | Fontes na original |\n|---|---|---|---|---|---|\n");

        for (EvalCase variant : variants) {
            EvalSummary ofVariant = summary.ofQuestion(variant.id());
            EvalSummary ofOriginal = summary.ofQuestion(variant.variantOf());

            section.append("| ").append(variant.id())
                    .append(" | ").append(variant.variantOf())
                    .append(" | ").append(ofVariant.passedAnswers()).append("/").append(ofVariant.answers())
                    .append(" | ").append(ofOriginal.passedAnswers()).append("/").append(ofOriginal.answers())
                    .append(" | ").append(percent(ofVariant.sourceRecall()))
                    .append(" | ").append(percent(ofOriginal.sourceRecall()))
                    .append(" |\n");
        }

        return section.append("\n").toString();
    }

    private String unexpectedAbstentions() {
        EvalSummary answerable = summary.matching(evalCase -> !evalCase.flags().expectsAbstention());

        return "Abstenções indevidas: " + answerable.unexpectedAbstentions() + " de " + answerable.answers()
                + " respostas a perguntas que têm resposta na base\n\n";
    }

    private String table(String title, Map<String, EvalSummary> groups) {
        StringBuilder section = new StringBuilder("## Por " + title.toLowerCase(Locale.ROOT) + "\n\n| " + title + " | Perguntas | Aprovação | Fontes | Termos |\n|---|---|---|---|---|\n");

        groups.forEach((group, ofGroup) -> section.append("| ").append(group)
                .append(" | ").append(ofGroup.questionIds().size())
                .append(" | ").append(percent(ofGroup.passRate()))
                .append(" | ").append(percent(ofGroup.sourceRecall()))
                .append(" | ").append(percent(ofGroup.termCoverage()))
                .append(" |\n"));

        return section.append("\n").toString();
    }

    private String byQuestion() {
        StringBuilder section = new StringBuilder("## Perguntas\n\n| Id | Categoria | Intenção | Aprovadas | Fontes | Termos | Tempo médio |\n|---|---|---|---|---|---|---|\n");

        for (String id : summary.questionIds()) {
            EvalSummary ofQuestion = summary.ofQuestion(id);
            EvalCase evalCase = ofQuestion.results().get(0).evalCase();

            section.append("| ").append(id)
                    .append(" | ").append(evalCase.category())
                    .append(" | ").append(evalCase.intent())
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
