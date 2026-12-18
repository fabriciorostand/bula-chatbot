package com.chatbot.bula.evals;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public class EvalSummary {

    private final List<EvalResult> results;

    public EvalSummary(List<EvalResult> results) {
        this.results = results;
    }

    public static String percent(double value) {
        return String.format(Locale.ROOT, "%.0f%%", value * 100);
    }

    public int answers() {
        return results.size();
    }

    public long passedAnswers() {
        return results.stream()
                .filter(EvalResult::passed)
                .count();
    }

    public long unexpectedAbstentions() {
        return results.stream()
                .filter(EvalResult::abstainedUnexpectedly)
                .count();
    }

    public double passRate() {
        return average(result -> result.passed() ? 1.0 : 0.0);
    }

    public double sourceRecall() {
        return average(EvalResult::sourceRecall);
    }

    public double termCoverage() {
        return average(EvalResult::termCoverage);
    }

    public double averageSeconds() {
        return average(result -> result.elapsed().toMillis() / 1000.0);
    }

    public long consistentQuestions() {
        return questionIds().stream()
                .filter(id -> ofQuestion(id).passedAnswers() == ofQuestion(id).answers())
                .count();
    }

    public List<String> questionIds() {
        return results.stream()
                .map(result -> result.evalCase().id())
                .distinct()
                .toList();
    }

    public List<String> groups(Function<EvalCase, String> grouping) {
        return results.stream()
                .map(result -> grouping.apply(result.evalCase()))
                .distinct()
                .toList();
    }

    public EvalSummary matching(Predicate<EvalCase> filter) {
        List<EvalResult> matching = results.stream()
                .filter(result -> filter.test(result.evalCase()))
                .toList();

        return new EvalSummary(matching);
    }

    public EvalSummary ofQuestion(String id) {
        return matching(evalCase -> evalCase.id().equals(id));
    }

    public EvalSummary ofRepetition(int repetition) {
        List<EvalResult> ofRepetition = results.stream()
                .filter(result -> result.repetition() == repetition)
                .toList();

        return new EvalSummary(ofRepetition);
    }

    public List<EvalResult> results() {
        return results;
    }

    private double average(ToDoubleFunction<EvalResult> metric) {
        return results.stream()
                .mapToDouble(metric)
                .average()
                .orElse(0.0);
    }

}
