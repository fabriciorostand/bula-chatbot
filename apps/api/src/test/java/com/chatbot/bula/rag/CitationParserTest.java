package com.chatbot.bula.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CitationParserTest {

    private final CitationParser parser = new CitationParser();

    @Test
    void readsClauseAfterArticle() {
        List<LegalCitation> citations = parser.parse("O que diz o art. 75, II da Lei 14.133?");

        assertThat(citations).containsExactly(new LegalCitation("75", null, "II", null, "14.133"));
    }

    @Test
    void readsClauseOfParagraph() {
        List<LegalCitation> citations = parser.parse("O que diz o art. 75, § 1º, I da Lei 14.133?");

        assertThat(citations).containsExactly(new LegalCitation("75", "§ 1º", "I", null, "14.133"));
    }

    @Test
    void readsClauseBeforeArticle() {
        List<LegalCitation> citations = parser.parse("o inciso II do caput do art. 75 da Lei nº 14.133/2021");

        assertThat(citations).containsExactly(new LegalCitation("75", null, "II", null, "14.133/2021"));
    }

    @Test
    void readsSubclauseBeforeArticle() {
        List<LegalCitation> citations = parser.parse("alínea c do inciso IV do art. 75");

        assertThat(citations).containsExactly(new LegalCitation("75", null, "IV", "c", "alínea c do inciso IV do art. 75"));
    }

    @Test
    void readsSoleParagraph() {
        List<LegalCitation> citations = parser.parse("O que diz o parágrafo único do art. 11 da Lei 14.133?");

        assertThat(citations).containsExactly(new LegalCitation("11", "parágrafo único", null, null, "14.133"));
    }

    @Test
    void readsArticleWithLetter() {
        List<LegalCitation> citations = parser.parse("O que diz o art. 44-A da Lei 14.133?");

        assertThat(citations).containsExactly(new LegalCitation("44-A", null, null, null, "14.133"));
    }

    @Test
    void writesTenthParagraphWithoutOrdinal() {
        List<LegalCitation> citations = parser.parse("artigo 3º, §10");

        assertThat(citations).containsExactly(new LegalCitation("3", "§ 10", null, null, "artigo 3º, §10"));
    }

    @Test
    void readsEachCitationOfComparison() {
        List<LegalCitation> citations = parser.parse("Compare o art. 24, II da Lei 8.666 com o art. 75, II da Lei 14.133");

        assertThat(citations).containsExactly(
                new LegalCitation("24", null, "II", null, "8.666"),
                new LegalCitation("75", null, "II", null, "14.133")
        );
    }

    @Test
    void keepsWholeQuestionAsScopeWhenLawIsNotNextToArticle() {
        List<LegalCitation> citations = parser.parse("Na Lei 14.133, o que diz o art. 75?");

        assertThat(citations).containsExactly(new LegalCitation("75", null, null, null, "Na Lei 14.133, o que diz o art. 75?"));
    }

    @Test
    void usesDefaultScopeWhenCitationDoesNotNameNorm() {
        List<LegalCitation> citations = parser.parse("Art. 4º Os órgãos adotarão a dispensa de licitação", "67/2021");

        assertThat(citations).containsExactly(new LegalCitation("4", null, null, null, "67/2021"));
    }

    @Test
    void keepsNamedNormOverDefaultScope() {
        List<LegalCitation> citations = parser.parse("no limite do inciso II do caput do art. 75 da Lei nº 14.133, de 2021", "67/2021");

        assertThat(citations).containsExactly(new LegalCitation("75", null, "II", null, "14.133"));
    }

    @Test
    void removesCitationKeepingSubject() {
        String subject = parser.withoutCitations("Qual o limite do art. 75, II da Lei 14.133 para compras?");

        assertThat(subject).isEqualTo("Qual o limite do   para compras?");
    }

    @Test
    void ignoresQuestionWithoutCitation() {
        List<LegalCitation> citations = parser.parse("Quais são as hipóteses de dispensa de licitação na Lei 14.133?");

        assertThat(citations).isEmpty();
    }

}
