package com.chatbot.bula.evals;

import java.util.List;
import java.util.Map;

public record EvalCase(

        String id,
        String type,
        String question,
        List<String> expectedSources,
        List<String> expectedTerms,
        List<String> forbiddenTerms

) {

    public Map<String, String> input() {
        return Map.of("question", question);
    }

    public Map<String, List<String>> expectedOutput() {
        return Map.of(
                "expectedSources", expectedSources,
                "expectedTerms", expectedTerms,
                "forbiddenTerms", forbiddenTerms
        );
    }

}
