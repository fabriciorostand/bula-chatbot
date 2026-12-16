package com.chatbot.bula.evals;

import java.util.List;

public record EvalCase(

        String id,
        String type,
        String question,
        List<String> expectedSources,
        List<String> expectedTerms,
        List<String> forbiddenTerms

) {
}
