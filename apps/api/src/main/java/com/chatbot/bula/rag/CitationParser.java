package com.chatbot.bula.rag;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class CitationParser {

    private static final String PARAGRAPH = "§\\s*\\d+[º°o]?(?:\\s*-\\s*[A-Z])?|[Pp]ar[aá]grafo\\s+[uú]nico";

    private static final Pattern CITATION = Pattern.compile(
            "(?:[Aa]l[ií]nea\\s+[\"“]?(?<subclauseBefore>[a-z])[\"”]?\\s+d[oa]\\s+)?"
                    + "(?:[Ii]nciso\\s+(?<clauseBefore>[IVXLC]+)\\s+d[oa]\\s+)?"
                    + "(?:(?<paragraphBefore>" + PARAGRAPH + ")\\s+d[oa]\\s+)?"
                    + "(?:caput\\s+d[oa]\\s+)?"
                    + "[Aa]rt(?:igo|\\.)?\\s*(?<article>\\d+(?:-[A-Za-z])?)[º°o]?"
                    + "(?:,\\s*(?<paragraph>" + PARAGRAPH + "))?"
                    + "(?:,\\s*(?:[Ii]nciso\\s+)?(?<clause>[IVXLC]+)\\b"
                    + "(?:,\\s*(?:[Aa]l[ií]nea\\s+)?[\"“]?(?<subclause>[a-z])[\"”]?(?![\\wÀ-ú]))?)?"
                    + "(?:,?\\s+d[ao]\\s+(?:[Ll]ei|IN|[Ii]nstru[çc][ãa]o\\s+[Nn]ormativa|[Dd]ecreto)\\s*(?:n[º°o.]*\\s*)?"
                    + "(?<document>\\d{1,3}(?:\\.\\d{3})*(?:/\\d{4})?))?");

    private static final Pattern PARAGRAPH_NUMBER = Pattern.compile("(\\d+)[º°o]?(?:\\s*-\\s*([A-Z]))?");

    public List<LegalCitation> parse(String text) {
        return parse(text, text);
    }

    public String withoutCitations(String text) {
        return CITATION.matcher(text).replaceAll(" ");
    }

    public List<LegalCitation> parse(String text, String defaultScope) {
        Matcher match = CITATION.matcher(text);
        List<LegalCitation> citations = new ArrayList<>();

        while (match.find()) {
            citations.add(citation(match, defaultScope));
        }

        return citations.stream()
                .distinct()
                .toList();
    }

    private LegalCitation citation(Matcher match, String defaultScope) {
        String paragraph = either(match.group("paragraphBefore"), match.group("paragraph"));

        return new LegalCitation(
                match.group("article").toUpperCase(Locale.ROOT),
                paragraph == null ? null : paragraphName(paragraph),
                either(match.group("clauseBefore"), match.group("clause")),
                either(match.group("subclauseBefore"), match.group("subclause")),
                either(match.group("document"), defaultScope)
        );
    }

    private String paragraphName(String paragraph) {
        Matcher number = PARAGRAPH_NUMBER.matcher(paragraph);

        if (!number.find()) {
            return "parágrafo único";
        }

        int value = Integer.parseInt(number.group(1));
        String name = value < 10 ? "§ " + value + "º" : "§ " + value;

        return number.group(2) == null ? name : name + "-" + number.group(2);
    }

    private String either(String first, String second) {
        return first != null ? first : second;
    }

}
