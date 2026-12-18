package com.chatbot.bula.rag;

import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class OriginalQuestion implements QueryTransformer {

    public static final String CONTEXT_KEY = "originalQuestion";

    @Override
    public Query transform(Query query) {
        Map<String, Object> context = new HashMap<>(query.context());
        context.put(CONTEXT_KEY, query.text());

        return query.mutate()
                .context(context)
                .build();
    }

}
