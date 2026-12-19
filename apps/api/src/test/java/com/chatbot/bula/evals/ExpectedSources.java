package com.chatbot.bula.evals;

import com.chatbot.bula.rag.CitationParser;
import com.chatbot.bula.rag.LegalReferences;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;

import java.util.List;

@RequiredArgsConstructor
public class ExpectedSources {

    private final LegalReferences legalReferences;
    private final CitationParser citationParser;

    public List<String> missingIn(List<Document> passages, List<String> expectedSources) {
        return expectedSources.stream()
                .filter(source -> passages.stream().noneMatch(passage -> covers(passage, source)))
                .toList();
    }

    private boolean covers(Document passage, String source) {
        String citation = legalReferences.citation(passage);

        if (!source.equals(citation) && !source.startsWith(citation + ", ")) {
            return false;
        }

        return citationParser.parse(source)
                .stream()
                .allMatch(provision -> legalReferences.holdsProvision(passage, provision));
    }

}
