package com.chatbot.bula.evals;

import com.chatbot.bula.domains.message.dtos.MessageResponse;
import com.chatbot.bula.rag.CitationParser;
import com.chatbot.bula.rag.LegalReferences;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.Baggage;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.context.propagation.TextMapSetter;
import org.springframework.ai.document.Document;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public class EvalRunner {

    private static final SpanContext UNSAMPLED = SpanContext.create(
            "0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331", TraceFlags.getDefault(), TraceState.getDefault());
    private static final TextMapSetter<HttpHeaders> HEADERS = (headers, key, value) -> headers.set(key, value);
    private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(5);

    private final RestClient restClient;
    private final TextMapPropagator propagator;
    private final Tracer tracer;
    private final Langfuse langfuse;
    private final ChatRequests chatRequests = new ChatRequests();
    private final ExpectedSources expectedSources;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public EvalRunner(ApplicationContext context, Langfuse langfuse) {
        OpenTelemetry openTelemetry = context.getBean(OpenTelemetry.class);
        int port = context.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(ANSWER_TIMEOUT);

        this.restClient = RestClient.builder()
                .baseUrl("http://localhost:" + port + "/api/chats")
                .requestFactory(requestFactory)
                .build();
        this.propagator = openTelemetry.getPropagators().getTextMapPropagator();
        this.tracer = openTelemetry.getTracer("evals");
        this.langfuse = langfuse;
        this.expectedSources = new ExpectedSources(context.getBean(LegalReferences.class), context.getBean(CitationParser.class));

        context.getBean(ObservationRegistry.class)
                .observationConfig()
                .observationHandler(chatRequests);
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
        Instant start = Instant.now();

        ResponseEntity<byte[]> response = restClient.post()
                .uri("/first-message")
                .headers(headers -> propagator.inject(Context.current(), headers, HEADERS))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .body(Map.of("message", evalCase.question()))
                .retrieve()
                .toEntity(byte[].class);

        List<MessageResponse> messages = messagesOf(new String(response.getBody(), StandardCharsets.UTF_8));

        String answer = messages.stream()
                .map(MessageResponse::content)
                .collect(Collectors.joining());

        List<String> sources = messages.get(messages.size() - 1)
                .sources();

        UUID chatId = UUID.fromString(response.getHeaders().getFirst("X-Chat-Id"));
        List<Document> passages = chatRequests.passagesOf(chatId);
        List<String> missingSources = expectedSources.missingIn(passages, evalCase.expectedSources());

        return new EvalResult(evalCase, repetition, sources, missingSources, answer, Duration.between(start, Instant.now()));
    }

    private List<MessageResponse> messagesOf(String stream) {
        return stream.lines()
                .filter(line -> line.startsWith("data:"))
                .map(line -> jsonMapper.readValue(line.substring("data:".length()), MessageResponse.class))
                .toList();
    }

    private void describe(Span span, EvalResult result, EvalExperiment experiment) {
        EvalCase evalCase = result.evalCase();

        span.setAttribute("langfuse.observation.input", jsonMapper.writeValueAsString(evalCase.question()));
        span.setAttribute("langfuse.observation.output", jsonMapper.writeValueAsString(result.answer()));
        span.setAttribute("langfuse.observation.metadata.retrievedSources", jsonMapper.writeValueAsString(result.retrievedSources()));
        span.setAttribute("langfuse.experiment.description", experiment.description());
        span.setAttribute("langfuse.experiment.item.expected_output", jsonMapper.writeValueAsString(evalCase.expectedOutput()));
        evalCase.metadata()
                .forEach((key, value) -> span.setAttribute("langfuse.experiment.item.metadata." + key, String.valueOf(value)));
    }

}
