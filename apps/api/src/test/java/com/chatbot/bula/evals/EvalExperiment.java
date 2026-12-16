package com.chatbot.bula.evals;

import io.opentelemetry.api.baggage.Baggage;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record EvalExperiment(

        String id,
        String name,
        String datasetId,
        EvalConfig config,
        String execution,
        int repetition

) {

    public EvalExperiment(String execution, EvalConfig config, int repetition, String datasetId) {
        this(UUID.randomUUID().toString(), execution + " · " + config.name() + " · rodada " + repetition,
                datasetId, config, execution, repetition);
    }

    public String description() {
        List<String> settings = new ArrayList<>();
        settings.add("modelo=" + config.model());

        config.properties().forEach((property, value) -> settings.add(property + "=" + value));

        return String.join(", ", settings);
    }

    public Baggage baggageOf(EvalCase evalCase, String rootSpanId) {
        return Baggage.builder()
                .put("langfuse.environment", "eval")
                .put("langfuse.experiment.id", id)
                .put("langfuse.experiment.name", name)
                .put("langfuse.experiment.dataset.id", datasetId)
                .put("langfuse.experiment.metadata.modelo", config.model())
                .put("langfuse.experiment.metadata.configuracao", config.name())
                .put("langfuse.experiment.metadata.execucao", execution)
                .put("langfuse.experiment.metadata.rodada", String.valueOf(repetition))
                .put("langfuse.experiment.item.id", evalCase.id())
                .put("langfuse.experiment.item.root_observation_id", rootSpanId)
                .build();
    }

}
