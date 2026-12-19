package com.chatbot.bula.rag;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractedReferencesTest {

    @Test
    void convertsArabicClauseToRoman() {
        ExtractedReferences.Citation citation = new ExtractedReferences.Citation("14.133/2021", "75", "", "2", "");

        assertThat(citation.toLegalCitation("14.133/2021")).isEqualTo(new LegalCitation("75", null, "II", null, "14.133/2021"));
    }

    @Test
    void namesParagraphLikeMetadata() {
        ExtractedReferences.Citation citation = new ExtractedReferences.Citation("", "75", "1º", "I", "");

        assertThat(citation.toLegalCitation("")).isEqualTo(new LegalCitation("75", "§ 1º", "I", null, ""));
    }

    @Test
    void namesSoleParagraph() {
        ExtractedReferences.Citation citation = new ExtractedReferences.Citation("14.133/2021", "11", "único", "", "");

        assertThat(citation.toLegalCitation("14.133/2021").paragraph()).isEqualTo("parágrafo único");
    }

    @Test
    void keepsLetterOfArticleAndSubclause() {
        ExtractedReferences.Citation citation = new ExtractedReferences.Citation("", "44-a", "", "XIV", "B");

        assertThat(citation.toLegalCitation("")).isEqualTo(new LegalCitation("44-A", null, "XIV", "b", ""));
    }

    @Test
    void ignoresCitationWithoutArticleNumber() {
        ExtractedReferences.Citation citation = new ExtractedReferences.Citation("", "não informado", "", "", "");

        assertThat(citation.citesArticle()).isFalse();
    }

    @Test
    void treatsMissingListsAsEmpty() {
        ExtractedReferences references = new ExtractedReferences(null, null);

        assertThat(references.norms()).isEmpty();
        assertThat(references.citations()).isEmpty();
    }

}
