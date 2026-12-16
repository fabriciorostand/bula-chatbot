package com.chatbot.bula.evals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record EvalMatrix(

        int repetitions,
        List<String> models,
        Map<String, Map<String, String>> parameters,
        List<Redundancy> redundancies

) {

    public record Redundancy(String when, String equals, String ignore) {
    }

    public List<EvalConfig> configs() {
        List<EvalConfig> configs = new ArrayList<>();

        for (String model : models) {
            for (Map<String, String> labels : combinations()) {
                configs.add(new EvalConfig(model, labels, valuesOf(labels)));
            }
        }

        return configs;
    }

    private List<Map<String, String>> combinations() {
        List<Map<String, String>> combinations = List.of(new LinkedHashMap<>());

        for (Map.Entry<String, Map<String, String>> parameter : parameters.entrySet()) {
            combinations = expand(combinations, parameter);
        }

        return combinations.stream()
                .map(this::withoutRedundancies)
                .distinct()
                .toList();
    }

    private List<Map<String, String>> expand(List<Map<String, String>> combinations,
                                             Map.Entry<String, Map<String, String>> parameter) {
        List<Map<String, String>> expanded = new ArrayList<>();

        for (Map<String, String> combination : combinations) {
            for (String label : parameter.getValue().keySet()) {
                Map<String, String> next = new LinkedHashMap<>(combination);
                next.put(parameter.getKey(), label);
                expanded.add(next);
            }
        }

        return expanded;
    }

    private Map<String, String> withoutRedundancies(Map<String, String> combination) {
        Map<String, String> cleaned = new LinkedHashMap<>(combination);

        for (Redundancy redundancy : redundancies) {
            if (matches(redundancy, combination)) {
                cleaned.remove(redundancy.ignore());
            }
        }

        return cleaned;
    }

    private boolean matches(Redundancy redundancy, Map<String, String> combination) {
        String label = combination.get(redundancy.when());

        if (label == null) {
            return false;
        }

        return parameters.get(redundancy.when())
                .get(label)
                .equals(redundancy.equals());
    }

    private Map<String, String> valuesOf(Map<String, String> labels) {
        Map<String, String> values = new LinkedHashMap<>();

        labels.forEach((property, label) -> values.put(property, parameters.get(property).get(label)));

        return values;
    }

}
