package com.chatbot.bula.rag;

import com.chatbot.bula.configs.langfuse.LlmCall;
import com.chatbot.bula.configs.ai.RetrievalProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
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
    private final ReferenceExtractor referenceExtractor;
    private final CitedProvisions citedProvisions;
    private final LegalReferences legalReferences;
    private final RetrievalProperties properties;

    @Override
    public List<Document> retrieve(Query query) {
        QuestionReferences references = referenceExtractor.extract(originalOf(query), previousUserMessagesOf(query));
        List<Document> cited = citedIn(references.citations(), query);
        List<Document> passages = Stream.concat(cited.stream(), relatedTo(query, references, cited).stream())
                .collect(Collectors.toMap(Document::getId, Function.identity(), (first, second) -> first, LinkedHashMap::new))
                .values()
                .stream()
                .limit(properties.totalLimit())
                .toList();

        return Stream.concat(passages.stream(), citedProvisions.valueUpdatesOf(passages).stream())
                .toList();
    }

    private List<Document> citedIn(List<LegalCitation> citations, Query query) {
        return citations.stream()
                .flatMap(citation -> citedProvisions.find(citation, query.text()).stream())
                .toList();
    }

    private String originalOf(Query query) {
        return (String) query.context()
                .getOrDefault(OriginalQuestion.CONTEXT_KEY, query.text());
    }

    private List<Document> relatedTo(Query query, QuestionReferences references, List<Document> cited) {
        List<String> searches = searchesFor(query, cited);
        List<String> mentioned = references.documentNames();

        if (mentioned.isEmpty()) {
            return fused(searches, documentCatalog.inForce(), properties.totalLimit());
        }

        List<String> documentNames = documentCatalog.withSuccessors(mentioned);

        if (!properties.splitByDocument() || documentNames.size() < 2) {
            return fused(searches, documentNames, properties.totalLimit());
        }

        int perDocument = properties.totalLimit() / documentNames.size();

        return documentNames.stream()
                .flatMap(documentName -> fused(searches, List.of(documentName), perDocument).stream())
                .toList();
    }

    private String previousUserMessagesOf(Query query) {
        return query.history().stream()
                .filter(message -> message.getMessageType() == MessageType.USER)
                .map(Message::getText)
                .collect(Collectors.joining("\n"));
    }

    private List<String> searchesFor(Query query, List<Document> cited) {
        if (!cited.isEmpty()) {
            return subjectsOf(Stream.of(query.text()))
                    .toList();
        }

        Stream<String> reformulations = Stream.concat(Stream.of(query.text()), alternativesTo(query.text()));

        return Stream.concat(Stream.of(originalOf(query)), subjectsOf(reformulations))
                .distinct()
                .toList();
    }

    private Stream<String> subjectsOf(Stream<String> searches) {
        List<String> documentNames = documentCatalog.all();

        return searches
                .map(search -> subjectOf(search, documentNames))
                .filter(search -> search.chars().anyMatch(Character::isLetter));
    }

    private String subjectOf(String search, List<String> documentNames) {
        String withoutCitations = citationParser.withoutCitations(search);

        return legalReferences.withoutDocuments(withoutCitations, documentNames)
                .trim();
    }

    private List<Document> fused(List<String> searches, List<String> documentNames, int limit) {
        List<List<Document>> rankings = searches.stream()
                .map(search -> provisionIndex.search(search, documentNames, properties.perQuery()))
                .map(this::closeToBest)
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

    private List<Document> closeToBest(List<Document> ranking) {
        if (properties.relativeCutoff() == null || ranking.isEmpty()) {
            return ranking;
        }

        double minimumSimilarity = ranking.get(0).getScore() - properties.relativeCutoff();

        return ranking.stream()
                .filter(passage -> passage.getScore() >= minimumSimilarity)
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
