package com.chatbot.bula.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LegalReferencesTest {

    private final LegalReferences legalReferences = new LegalReferences(new CitationParser());

    @Test
    void citesArticleOfLaw() {
        Document passage = new Document("Art. 75. É dispensável a licitação:", Map.of(
                "documento", "14.133/2021",
                "norma", "Lei",
                "artigo", "75",
                "anexo", ""
        ));

        assertThat(legalReferences.citation(passage)).isEqualTo("Lei 14.133/2021, art. 75");
    }

    @Test
    void citesAnnexOfDecree() {
        Document passage = new Document("Art. 75, caput, inciso II: R$ 65.492,11", Map.of(
                "documento", "12.807/2025",
                "norma", "Decreto",
                "artigo", "",
                "anexo", "único"
        ));

        assertThat(legalReferences.citation(passage)).isEqualTo("Decreto 12.807/2025, Anexo único");
    }

    @Test
    void removesMentionOfNormInBase() {
        String subject = legalReferences.withoutDocuments("Quais as modalidades na Lei nº 8.666/1993 e na 14.133?", List.of("8.666/1993", "14.133/2021"));

        assertThat(subject).isEqualTo("Quais as modalidades na   e na  ?");
    }

    @Test
    void keepsValuesAndNormsOutsideBase() {
        String subject = legalReferences.withoutDocuments("Compras até R$ 65.492,11 pela Lei 13.303", List.of("14.133/2021"));

        assertThat(subject).isEqualTo("Compras até R$ 65.492,11 pela Lei 13.303");
    }

    @Test
    void findsUpdatedProvisionCitedByOtherNorm() {
        Document passage = instructionPassage("II - contratação de bens e serviços, no limite do disposto no inciso II do caput do art. 75 da Lei nº 14.133, de 2021;");

        assertThat(legalReferences.citesProvisionUpdatedBy(passage, updateOf("75", Map.of("caput", List.of("II"))))).isTrue();
    }

    @Test
    void ignoresOtherClauseOfCitedArticle() {
        Document passage = instructionPassage("II - contratação de bens e serviços, no limite do disposto no inciso II do caput do art. 75 da Lei nº 14.133, de 2021;");

        assertThat(legalReferences.citesProvisionUpdatedBy(passage, updateOf("75", Map.of("caput", List.of("I"))))).isFalse();
    }

    @Test
    void readsArticleWithoutNormAsArticleOfPassageItself() {
        Document passage = instructionPassage("Art. 6º O procedimento de dispensa de licitação será divulgado no PNCP.");

        assertThat(legalReferences.citesProvisionUpdatedBy(passage, updateOf("6", Map.of("caput", List.of("XXII"))))).isFalse();
    }

    @Test
    void leavesOwnArticleToMetadata() {
        Document passage = new Document("LEI Nº 14.133 | Art. 75. É dispensável a licitação: § 4º As contratações serão preferencialmente pagas por meio de cartão.", Map.of(
                "documento", "14.133/2021",
                "artigo", "75"
        ));

        assertThat(legalReferences.citesProvisionUpdatedBy(passage, updateOf("75", Map.of("caput", List.of("II"))))).isFalse();
    }

    private Document instructionPassage(String text) {
        return new Document("INSTRUÇÃO NORMATIVA SEGES/ME Nº 67 | Art. 4º Os órgãos adotarão a dispensa de licitação: " + text, Map.of(
                "documento", "67/2021",
                "artigo", "4"
        ));
    }

    private Document updateOf(String article, Map<String, List<String>> clause) {
        return new Document("Art. " + article + ", caput: R$ 1,00", Map.of(
                "documento", "12.807/2025",
                "artigo", "",
                "atualiza", Map.of(
                        "documento", "14.133/2021",
                        "norma", "Lei",
                        "artigo", article,
                        "paragrafo", List.of(),
                        "inciso", clause,
                        "alinea", Map.of(),
                        "item", Map.of()
                )
        ));
    }

}
