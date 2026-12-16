package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CitationExtractor implements QueryTransformer {

    public static final String CITATIONS = "citations";

    private final CitationParser citationParser;

    @Override
    public Query transform(Query query) {
        Map<String, Object> context = new HashMap<>(query.context());
        context.put(CITATIONS, citationParser.parse(query.text()));

        return query.mutate()
                .context(context)
                .build();
    }

}
