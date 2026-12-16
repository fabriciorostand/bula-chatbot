package com.chatbot.bula.evals;

import com.chatbot.bula.rag.LegalReferences;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class EvalRunner {

    private static final SpanContext UNSAMPLED = SpanContext.create(
            "0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331", TraceFlags.getDefault(), TraceState.getDefault());

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final LegalReferences legalReferences;
    private final Tracer tracer;
    private final Langfuse langfuse;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public EvalRunner(ApplicationContext context, Langfuse langfuse) {
        this.chatClient = context.getBean("chatClient", ChatClient.class);
        this.chatMemory = context.getBean(ChatMemory.class);
        this.legalReferences = context.getBean(LegalReferences.class);
        this.tracer = context.getBean(OpenTelemetry.class).getTracer("evals");
        this.langfuse = langfuse;
    }

    public void warmUp(EvalCase evalCase) {
        try (Scope scope = Context.root().with(Span.wrap(UNSAMPLED)).makeCurrent()) {
            answer(evalCase, 0);
        }
    }

    public EvalResult run(EvalCase evalCase, EvalExperiment experiment) {
        Span span = tracer.spanBuilder("responder-pergunta")
                .setNoParent()
                .startSpan();

        Baggage baggage = experiment.baggageOf(evalCase, span.getSpanContext().getSpanId());
        baggage.forEach((key, entry) -> span.setAttribute(key, entry.getValue()));

        try (Scope scope = Context.current().with(span).with(baggage).makeCurrent()) {
            EvalResult result = answer(evalCase, experiment.repetition());

            describe(span, result, experiment);
            langfuse.score(span.getSpanContext(), result);

            return result;
        } finally {
            span.end();
        }
    }

    private EvalResult answer(EvalCase evalCase, int repetition) {
        String conversationId = UUID.randomUUID().toString();
        Instant start = Instant.now();

        ChatClientResponse response = chatClient.prompt()
                .user(evalCase.question())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .chatClientResponse();

        chatMemory.clear(conversationId);

        String answer = response.chatResponse()
                .getResult()
                .getOutput()
                .getText();

        return new EvalResult(evalCase, repetition, sourcesOf(response), answer, Duration.between(start, Instant.now()));
    }

    private void describe(Span span, EvalResult result, EvalExperiment experiment) {
        EvalCase evalCase = result.evalCase();

        span.setAttribute("langfuse.observation.input", jsonMapper.writeValueAsString(evalCase.question()));
        span.setAttribute("langfuse.observation.output", jsonMapper.writeValueAsString(result.answer()));
        span.setAttribute("langfuse.observation.metadata.retrievedSources", jsonMapper.writeValueAsString(result.retrievedSources()));
        span.setAttribute("langfuse.experiment.description", experiment.description());
        span.setAttribute("langfuse.experiment.item.expected_output", jsonMapper.writeValueAsString(evalCase.expectedOutput()));
        span.setAttribute("langfuse.experiment.item.metadata.type", evalCase.type());
    }

    @SuppressWarnings("unchecked")
    private List<String> sourcesOf(ChatClientResponse response) {
        List<Document> documents = (List<Document>) response.context()
                .get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);

        return documents.stream()
                .map(document -> legalReferences.documentName(document) + "|" + legalReferences.article(document))
                .toList();
    }

}
