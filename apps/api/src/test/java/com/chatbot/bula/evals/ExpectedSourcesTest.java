package com.chatbot.bula.evals;

import com.chatbot.bula.rag.CitationParser;
import com.chatbot.bula.rag.LegalReferences;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExpectedSourcesTest {

    private final CitationParser citationParser = new CitationParser();
    private final ExpectedSources expectedSources = new ExpectedSources(new LegalReferences(citationParser), citationParser);

    @Test
    void acceptsAnyPassageOfExpectedArticle() {
        List<Document> passages = List.of(passageOfArticle75(List.of(), Map.of("caput", List.of("I", "II", "III"))));

        assertThat(expectedSources.missingIn(passages, List.of("Lei 14.133/2021, art. 75"))).isEmpty();
    }

    @Test
    void missesClauseHeldByAnotherPassageOfSameArticle() {
        List<Document> passages = List.of(passageOfArticle75(List.of(), Map.of("caput", List.of("I", "II", "III"))));

        assertThat(expectedSources.missingIn(passages, List.of("Lei 14.133/2021, art. 75, § 1º, I")))
                .containsExactly("Lei 14.133/2021, art. 75, § 1º, I");
    }

    @Test
    void findsClauseOfParagraph() {
        List<Document> passages = List.of(
                passageOfArticle75(List.of(), Map.of("caput", List.of("I", "II", "III"))),
                passageOfArticle75(List.of("§ 1º", "§ 2º"), Map.of("caput", List.of("XVIII"), "§ 1º", List.of("I", "II")))
        );

        assertThat(expectedSources.missingIn(passages, List.of("Lei 14.133/2021, art. 75, § 1º, I"))).isEmpty();
    }

    @Test
    void findsClauseOfCaput() {
        List<Document> passages = List.of(passageOfArticle75(List.of(), Map.of("caput", List.of("I", "II", "III"))));

        assertThat(expectedSources.missingIn(passages, List.of("Lei 14.133/2021, art. 75, II"))).isEmpty();
    }

    @Test
    void findsParagraph() {
        List<Document> passages = List.of(passageOfArticle75(List.of("§ 3º", "§ 4º"), Map.of()));

        assertThat(expectedSources.missingIn(passages, List.of("Lei 14.133/2021, art. 75, § 4º"))).isEmpty();
    }

    @Test
    void doesNotTakeArticleForAnotherWithSamePrefix() {
        Document passage = new Document("Art. 7º Caberá à autoridade máxima do órgão", Map.of(
                "documento", "14.133/2021",
                "norma", "Lei",
                "artigo", "7",
                "anexo", "",
                "paragrafo", List.of(),
                "inciso", Map.of()
        ));

        assertThat(expectedSources.missingIn(List.of(passage), List.of("Lei 14.133/2021, art. 75")))
                .containsExactly("Lei 14.133/2021, art. 75");
    }

    @Test
    void acceptsAnnexOfDecree() {
        Document passage = new Document("Art. 75, caput, inciso II: R$ 65.492,11", Map.of(
                "documento", "12.807/2025",
                "norma", "Decreto",
                "artigo", "",
                "anexo", "único"
        ));

        assertThat(expectedSources.missingIn(List.of(passage), List.of("Decreto 12.807/2025, Anexo único"))).isEmpty();
    }

    private Document passageOfArticle75(List<String> paragraphs, Map<String, List<String>> clauses) {
        return new Document("Art. 75. É dispensável a licitação:", Map.of(
                "documento", "14.133/2021",
                "norma", "Lei",
                "artigo", "75",
                "anexo", "",
                "paragrafo", paragraphs,
                "inciso", clauses
        ));
    }

}
