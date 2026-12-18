package com.chatbot.bula.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SourceFormatterTest {

    private final SourceFormatter formatter = new SourceFormatter(new LegalReferences(new CitationParser()));

    private final Document article = new Document("Art. 75. II - valores inferiores a R$ 50.000,00", Map.of(
            "documento", "14.133/2021",
            "norma", "Lei",
            "status", "Vigente",
            "artigo", "75",
            "paragrafo", List.of(),
            "inciso", Map.of("caput", List.of("I", "II")),
            "anexo", "",
            "atualiza", Map.of()
    ));

    @Test
    void joinsUpdatedValueToArticle() {
        Document update = updateOf("75", Map.of("caput", List.of("II")));

        String sources = formatter.apply(List.of(article, update));

        assertThat(sources).isEqualTo("""
                Fonte: 14.133/2021 (Vigente)
                Art. 75. II - valores inferiores a R$ 50.000,00
                Valor atualizado pelo Decreto 12.807/2025, Anexo único (Vigente): Art. 75, caput, inciso II: R$ 65.492,11""");
    }

    @Test
    void joinsUpdatedValueToPassageCitingIt() {
        Document instruction = new Document("Art. 4º II - contratação de bens e serviços, no limite do inciso II do caput do art. 75 da Lei nº 14.133, de 2021", Map.of(
                "documento", "67/2021",
                "norma", "Instrução Normativa",
                "status", "Vigente",
                "artigo", "4",
                "paragrafo", List.of(),
                "inciso", Map.of("caput", List.of("II")),
                "anexo", "",
                "atualiza", Map.of()
        ));

        String sources = formatter.apply(List.of(instruction, updateOf("75", Map.of("caput", List.of("II")))));

        assertThat(sources).isEqualTo("""
                Fonte: 67/2021 (Vigente)
                Art. 4º II - contratação de bens e serviços, no limite do inciso II do caput do art. 75 da Lei nº 14.133, de 2021
                Valor atualizado pelo Decreto 12.807/2025, Anexo único (Vigente): Art. 75, caput, inciso II: R$ 65.492,11""");
    }

    @Test
    void prefersArticleItselfOverPassageCitingIt() {
        Document instruction = new Document("Art. 4º II - no limite do inciso II do caput do art. 75 da Lei nº 14.133, de 2021", Map.of(
                "documento", "67/2021",
                "norma", "Instrução Normativa",
                "status", "Vigente",
                "artigo", "4",
                "anexo", "",
                "atualiza", Map.of()
        ));

        String sources = formatter.apply(List.of(instruction, article, updateOf("75", Map.of("caput", List.of("II")))));

        assertThat(sources).endsWith("Art. 75. II - valores inferiores a R$ 50.000,00\nValor atualizado pelo Decreto 12.807/2025, Anexo único (Vigente): Art. 75, caput, inciso II: R$ 65.492,11");
    }

    @Test
    void keepsUpdateApartWhenArticleWasNotRetrieved() {
        Document update = updateOf("6", Map.of("caput", List.of("XXII")));

        String sources = formatter.apply(List.of(article, update));

        assertThat(sources).contains("Fonte: 12.807/2025 (Vigente)\nArt. 6º");
    }

    private Document updateOf(String article, Map<String, List<String>> clause) {
        String text = "Art. " + article + (article.equals("75") ? ", caput, inciso II: R$ 65.492,11" : "º, caput, inciso XXII");

        return new Document(text, Map.of(
                "documento", "12.807/2025",
                "norma", "Decreto",
                "status", "Vigente",
                "artigo", "",
                "anexo", "único",
                "atualiza", Map.of(
                        "documento", "14.133/2021",
                        "norma", "Lei",
                        "artigo", article,
                        "paragrafo", List.of(),
                        "inciso", clause
                )
        ));
    }

}
