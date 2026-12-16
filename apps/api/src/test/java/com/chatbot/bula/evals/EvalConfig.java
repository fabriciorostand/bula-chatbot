package com.chatbot.bula.evals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record EvalConfig(

        String model,
        Map<String, String> labels,
        Map<String, String> properties

) {

    public String name() {
        List<String> parts = new ArrayList<>();
        parts.add(model);
        parts.addAll(labels.values());

        return String.join(" · ", parts);
    }

    public String fileName() {
        return name().replaceAll("[^A-Za-z0-9.]+", "-");
    }

    public String[] arguments() {
        List<String> arguments = new ArrayList<>();
        arguments.add("--spring.ai.ollama.chat.options.model=" + model);

        properties.forEach((property, value) -> arguments.add("--" + property + "=" + value));

        return arguments.toArray(String[]::new);
    }

}
