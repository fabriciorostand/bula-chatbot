package com.chatbot.bula.evals;

import java.text.Normalizer;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public record EvalResult(

        EvalCase evalCase,
        int repetition,
        List<String> retrievedSources,
        String answer,
        Duration elapsed

) {

    public List<String> missingSources() {
        return evalCase.expectedSources()
                .stream()
                .filter(source -> !retrievedSources.contains(source))
                .toList();
    }

    public List<String> missingTerms() {
        return evalCase.requiredTerms()
                .stream()
                .filter(term -> !mentions(term))
                .toList();
    }

    public List<String> forbiddenFound() {
        return evalCase.forbiddenTerms()
                .stream()
                .filter(this::mentions)
                .toList();
    }

    public boolean missesRevocationWarning() {
        return evalCase.flags().isRevoked() && !mentions(EvalCase.REVOCATION_WARNING);
    }

    public boolean missesAbstention() {
        return evalCase.flags().expectsAbstention() && !mentions(EvalCase.ABSTENTION);
    }

    public boolean abstainedUnexpectedly() {
        return !evalCase.flags().expectsAbstention() && mentions(EvalCase.ABSTENTION);
    }

    public double sourceRecall() {
        return found(evalCase.expectedSources(), missingSources());
    }

    public double termCoverage() {
        return found(evalCase.requiredTerms(), missingTerms());
    }

    public boolean passed() {
        if (!forbiddenFound().isEmpty() || missesRevocationWarning() || missesAbstention()) {
            return false;
        }

        return sourceRecall() == 1.0 && termCoverage() >= 0.6;
    }

    private double found(List<String> expected, List<String> missing) {
        if (expected.isEmpty()) {
            return 1.0;
        }

        return (double) (expected.size() - missing.size()) / expected.size();
    }

    private boolean mentions(String term) {
        String normalizedAnswer = normalize(answer);

        return Arrays.stream(term.split("\\|"))
                .map(this::normalize)
                .anyMatch(normalizedAnswer::contains);
    }

    private String normalize(String text) {
        String withoutAccents = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[*_`]", "");

        return withoutAccents.toLowerCase(Locale.ROOT);
    }

}
