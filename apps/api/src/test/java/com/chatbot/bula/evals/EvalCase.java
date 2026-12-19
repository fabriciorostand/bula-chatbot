package com.chatbot.bula.evals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public record EvalCase(

        String id,
        String variantOf,
        String category,
        String intent,
        Flags flags,
        String question,
        List<String> expectedSources,
        List<String> expectedTerms,
        List<String> forbiddenTerms

) {

    public static final String REVOCATION_WARNING = "revogada|revogação|revogou";
    public static final String ABSTENTION =
            "não foi localizad|não localizei|não encontrei|não foi encontrad|não consta|não há previsão|não existe|não possui|não prevê";

    public boolean multiSource() {
        return expectedSources.size() > 1;
    }

    public boolean isVariant() {
        return variantOf != null;
    }

    public List<String> mandatoryTerms() {
        List<String> mandatory = new ArrayList<>();

        if (flags.isRevoked()) {
            mandatory.add(REVOCATION_WARNING);
        }

        if (flags.expectsAbstention()) {
            mandatory.add(ABSTENTION);
        }

        return mandatory;
    }

    public List<String> requiredTerms() {
        return Stream.concat(expectedTerms.stream(), mandatoryTerms().stream())
                .toList();
    }

    public Map<String, String> input() {
        return Map.of("question", question);
    }

    public Map<String, List<String>> expectedOutput() {
        return Map.of(
                "expectedSources", expectedSources,
                "expectedTerms", requiredTerms(),
                "forbiddenTerms", forbiddenTerms
        );
    }

    public Map<String, Object> metadata() {
        return Map.of(
                "category", category,
                "intent", intent,
                "isRevoked", flags.isRevoked(),
                "isAmbiguous", flags.isAmbiguous(),
                "expectsAbstention", flags.expectsAbstention(),
                "isColloquial", flags.isColloquial(),
                "multiSource", multiSource(),
                "variantOf", isVariant() ? variantOf : ""
        );
    }

    public record Flags(boolean isRevoked, boolean isAmbiguous, boolean expectsAbstention, boolean isColloquial) {
    }

}
