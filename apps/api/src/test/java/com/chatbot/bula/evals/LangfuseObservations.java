package com.chatbot.bula.evals;

import com.chatbot.bula.rag.LegalReferences;
import com.chatbot.bula.rag.RagStep;
import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.advisor.observation.AdvisorObservationContext;
import org.springframework.ai.chat.client.observation.ChatClientObservationContext;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.observation.EmbeddingModelObservationContext;
import org.springframework.ai.vectorstore.observation.VectorStoreObservationContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public class LangfuseObservations {

    private static final String RAG_ADVISOR = "RetrievalAugmentationAdvisor";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Bean
    public ObservationPredicate onlyRagAdvisor() {
        return (name, context) -> !(context instanceof AdvisorObservationContext advisor)
                || advisor.getAdvisorName().equals(RAG_ADVISOR);
    }

    @Bean
    public ObservationFilter langfuseAttributes(LegalReferences legalReferences, ObjectProvider<ObservationRegistry> registry) {
        return context -> {
            if (context instanceof ChatModelObservationContext chat && chat.getResponse() != null) {
                describeGeneration(chat, registry.getObject());
            }

            if (context instanceof VectorStoreObservationContext search && search.getQueryResponse() != null) {
                describeRetrieval(search, legalReferences);
            }

            if (context instanceof EmbeddingModelObservationContext) {
                typed(context, "embedding");
            }

            if (context instanceof ChatClientObservationContext || context instanceof AdvisorObservationContext) {
                typed(context, "chain");
            }

            return context;
        };
    }

    private void describeGeneration(ChatModelObservationContext chat, ObservationRegistry registry) {
        List<Map<String, String>> prompt = chat.getRequest()
                .getInstructions()
                .stream()
                .map(this::messageOf)
                .toList();

        List<String> completion = chat.getResponse()
                .getResults()
                .stream()
                .map(Generation::getOutput)
                .map(Message::getText)
                .toList();

        typed(chat, "generation");
        currentStep(registry).ifPresent(step -> chat.setContextualName(step.getLabel()));
        chat.addHighCardinalityKeyValue(KeyValue.of("langfuse.observation.input", jsonMapper.writeValueAsString(prompt)));
        chat.addHighCardinalityKeyValue(KeyValue.of("langfuse.observation.output", jsonMapper.writeValueAsString(String.join("\n", completion))));
    }

    private void describeRetrieval(VectorStoreObservationContext search, LegalReferences legalReferences) {
        List<Map<String, Object>> passages = search.getQueryResponse()
                .stream()
                .map(document -> passageOf(document, legalReferences))
                .toList();

        typed(search, "retriever");
        search.setContextualName("buscar-trechos");
        search.addHighCardinalityKeyValue(KeyValue.of("langfuse.observation.input", jsonMapper.writeValueAsString(search.getQueryRequest().getQuery())));
        search.addHighCardinalityKeyValue(KeyValue.of("langfuse.observation.output", jsonMapper.writeValueAsString(passages)));
    }

    private Optional<RagStep> currentStep(ObservationRegistry registry) {
        Observation.Scope scope = registry.getCurrentObservationScope();

        while (scope != null && !(scope.getCurrentObservation().getContextView() instanceof ChatClientObservationContext)) {
            scope = scope.getPreviousObservationScope();
        }

        if (scope == null) {
            return Optional.empty();
        }

        ChatClientObservationContext client = (ChatClientObservationContext) scope.getCurrentObservation().getContextView();

        return Optional.ofNullable((RagStep) client.getRequest().context().get(RagStep.PARAM));
    }

    private Map<String, Object> passageOf(Document document, LegalReferences legalReferences) {
        return Map.of(
                "source", legalReferences.documentName(document) + "|" + legalReferences.article(document),
                "score", document.getScore(),
                "text", document.getText()
        );
    }

    private Map<String, String> messageOf(Message message) {
        return Map.of(
                "role", message.getMessageType().getValue(),
                "content", message.getText()
        );
    }

    private void typed(Observation.Context context, String type) {
        context.addHighCardinalityKeyValue(KeyValue.of("langfuse.observation.type", type));
    }

}
