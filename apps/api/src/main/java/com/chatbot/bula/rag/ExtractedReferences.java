package com.chatbot.bula.rag;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public record ExtractedReferences(

        List<String> norms,
        List<Citation> citations

) {

    private static final List<Map.Entry<Integer, String>> ROMAN_NUMERALS = List.of(
            Map.entry(100, "C"), Map.entry(90, "XC"), Map.entry(50, "L"), Map.entry(40, "XL"),
            Map.entry(10, "X"), Map.entry(9, "IX"), Map.entry(5, "V"), Map.entry(4, "IV"), Map.entry(1, "I"));

    public ExtractedReferences {
        norms = norms == null ? List.of() : norms;
        citations = citations == null ? List.of() : citations;
    }

    public record Citation(String norm, String article, String paragraph, String clause, String subclause) {

        public boolean citesArticle() {
            return article != null && article.chars().anyMatch(Character::isDigit);
        }

        public LegalCitation toLegalCitation(String scope) {
            return new LegalCitation(
                    article.trim().toUpperCase(Locale.ROOT),
                    isPresent(paragraph) ? paragraphName() : null,
                    isPresent(clause) ? romanClause() : null,
                    isPresent(subclause) ? subclause.trim().toLowerCase(Locale.ROOT) : null,
                    scope
            );
        }

        private String paragraphName() {
            String number = paragraph.replaceAll("\\D", "");

            if (number.isEmpty()) {
                return "parágrafo único";
            }

            int value = Integer.parseInt(number);

            return value < 10 ? "§ " + value + "º" : "§ " + value;
        }

        private String romanClause() {
            String value = clause.trim().toUpperCase(Locale.ROOT);

            if (!value.chars().allMatch(Character::isDigit)) {
                return value;
            }

            int remaining = Integer.parseInt(value);
            StringBuilder roman = new StringBuilder();

            for (Map.Entry<Integer, String> numeral : ROMAN_NUMERALS) {
                while (remaining >= numeral.getKey()) {
                    roman.append(numeral.getValue());
                    remaining -= numeral.getKey();
                }
            }

            return roman.toString();
        }

        private static boolean isPresent(String field) {
            return field != null && !field.isBlank();
        }

    }

}
