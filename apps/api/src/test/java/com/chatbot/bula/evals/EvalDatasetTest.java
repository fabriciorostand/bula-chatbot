package com.chatbot.bula.evals;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class EvalDatasetTest {

    private final JsonMapper jsonMapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();

    @Test
    void variantsExpectSameAsOriginal() throws IOException {
        List<EvalCase> cases = questions();
        Map<String, EvalCase> byId = cases.stream()
                .collect(Collectors.toMap(EvalCase::id, Function.identity()));

        List<EvalCase> variants = cases.stream()
                .filter(EvalCase::isVariant)
                .toList();

        assertThat(variants).isNotEmpty();
        assertThat(variants).allSatisfy(variant -> {
            EvalCase original = byId.get(variant.variantOf());

            assertThat(original).isNotNull();
            assertThat(variant.expectedSources()).isEqualTo(original.expectedSources());
            assertThat(variant.expectedTerms()).isEqualTo(original.expectedTerms());
        });
    }

    @Test
    void onlyVariantsAreColloquial() throws IOException {
        assertThat(questions()).allSatisfy(evalCase ->
                assertThat(evalCase.flags().isColloquial()).isEqualTo(evalCase.isVariant()));
    }

    private List<EvalCase> questions() throws IOException {
        try (InputStream content = new ClassPathResource("evals/datasets/questions.json").getInputStream()) {
            return jsonMapper.readValue(content, new TypeReference<>() {});
        }
    }

}
