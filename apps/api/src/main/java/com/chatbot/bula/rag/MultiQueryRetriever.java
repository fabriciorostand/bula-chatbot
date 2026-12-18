package com.chatbot.bula.rag;

import com.chatbot.bula.configs.langfuse.LlmCall;
import com.chatbot.bula.configs.ai.RetrievalProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class MultiQueryRetriever implements DocumentRetriever {

    private static final int RRF_K = 60;

    private static final Comparator<Document> BY_SCORE = Comparator.comparingDouble(Document::getScore);

    private final ProvisionIndex provisionIndex;
    private final ChatClient transformerChatClient;
    private final PromptTemplate queryExpansionTemplate;
    private final DocumentCatalog documentCatalog;
    private final CitationParser citationParser;
    private final CitedProvisions citedProvisions;
    private final LegalReferences legalReferences;
    private final RetrievalProperties properties;

    @Override
    public List<Document> retrieve(Query query) {
        List<Document> passages = Stream.concat(citedIn(query).stream(), relatedTo(query).stream())
                .collect(Collectors.toMap(Document::getId, Function.identity(), (first, second) -> first, LinkedHashMap::new))
                .values()
                .stream()
                .limit(properties.totalLimit())
                .toList();

        return Stream.concat(passages.stream(), citedProvisions.valueUpdatesOf(passages).stream())
                .toList();
    }

    private List<Document> citedIn(Query query) {
        return citationsOf(query).stream()
                .flatMap(citation -> citedProvisions.find(citation, query.text()).stream())
                .toList();
    }

    private List<LegalCitation> citationsOf(Query query) {
        return questionsOf(query).stream()
                .flatMap(question -> citationParser.parse(question).stream())
                .distinct()
                .toList();
    }

    private List<String> questionsOf(Query query) {
        String original = (String) query.context()
                .getOrDefault(OriginalQuestion.CONTEXT_KEY, query.text());

        return Stream.of(original, query.text())
                .distinct()
                .toList();
    }

    private List<Document> relatedTo(Query query) {
        List<String> searches = searchesFor(query);
        List<String> mentioned = documentCatalog.mentionedIn(query.text());
        List<String> documentNames = mentioned.isEmpty() ? documentCatalog.inForce() : mentioned;

        if (!properties.splitByDocument() || mentioned.size() < 2) {
            return fused(searches, documentNames, properties.totalLimit());
        }

        int perDocument = properties.totalLimit() / mentioned.size();

        return mentioned.stream()
                .flatMap(documentName -> fused(searches, List.of(documentName), perDocument).stream())
                .toList();
    }

    private List<String> searchesFor(Query query) {
        List<String> documentNames = documentCatalog.all();

        return Stream.concat(questionsOf(query).stream(), alternativesTo(query.text()))
                .map(search -> subjectOf(search, documentNames))
                .filter(search -> search.chars().anyMatch(Character::isLetter))
                .distinct()
                .toList();
    }

    private String subjectOf(String search, List<String> documentNames) {
        String withoutCitations = citationParser.withoutCitations(search);

        return legalReferences.withoutDocuments(withoutCitations, documentNames)
                .trim();
    }

    private List<Document> fused(List<String> searches, List<String> documentNames, int limit) {
        List<List<Document>> rankings = searches.stream()
                .map(search -> provisionIndex.search(search, documentNames, properties.perQuery()))
                .toList();

        Map<String, Double> scores = rankings.stream()
                .flatMap(this::reciprocalRanks)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, Double::sum));

        return rankings.stream()
                .flatMap(List::stream)
                .collect(Collectors.toMap(Document::getId, Function.identity(), (first, second) -> first, LinkedHashMap::new))
                .values()
                .stream()
                .map(passage -> passage.mutate().score(scores.get(passage.getId())).build())
                .sorted(BY_SCORE.reversed())
                .limit(limit)
                .toList();
    }

    private Stream<Map.Entry<String, Double>> reciprocalRanks(List<Document> ranking) {
        return IntStream.range(0, ranking.size())
                .mapToObj(position -> Map.entry(ranking.get(position).getId(), 1.0 / (RRF_K + position + 1)));
    }

    private Stream<String> alternativesTo(String query) {
        if (properties.maxExpansions() == 0) {
            return Stream.empty();
        }

        return transformerChatClient.prompt()
                .user(queryExpansionTemplate.render(Map.of("query", query)))
                .advisors(advisors -> advisors.param(LlmCall.PARAM, LlmCall.EXPAND_SEARCH))
                .call()
                .content()
                .lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .limit(properties.maxExpansions());
    }

}
