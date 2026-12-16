package com.chatbot.bula.rag;

import com.chatbot.bula.configs.RetrievalProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class MultiQueryRetriever implements DocumentRetriever {

    private static final Comparator<Document> BY_SCORE = Comparator.comparingDouble(Document::getScore);

    private final VectorStore vectorStore;
    private final ChatClient transformerChatClient;
    private final PromptTemplate queryExpansionTemplate;
    private final DocumentCatalog documentCatalog;
    private final CitationParser citationParser;
    private final CitedProvisions citedProvisions;
    private final RetrievalProperties properties;

    @Override
    public List<Document> retrieve(Query query) {
        Map<String, Document> passages = Stream.concat(citedIn(query).stream(), relatedTo(query).stream())
                .collect(Collectors.toMap(Document::getId, Function.identity(), (first, second) -> first, LinkedHashMap::new));

        return passages.values()
                .stream()
                .limit(properties.totalLimit())
                .toList();
    }

    private List<Document> citedIn(Query query) {
        return citationsOf(query).stream()
                .flatMap(citation -> citedProvisions.find(citation, query.text()).stream())
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<LegalCitation> citationsOf(Query query) {
        List<LegalCitation> original = (List<LegalCitation>) query.context()
                .getOrDefault(CitationExtractor.CITATIONS, List.of());

        return Stream.concat(original.stream(), citationParser.parse(query.text()).stream())
                .distinct()
                .toList();
    }

    private List<Document> relatedTo(Query query) {
        List<String> queries = expandQueries(query.text());
        List<String> documentNames = documentsToSplit(query.text());

        if (documentNames.size() < 2) {
            return bestOf(requests(queries), properties.totalLimit());
        }

        int perDocument = properties.totalLimit() / documentNames.size();

        return documentNames.stream()
                .flatMap(documentName -> bestOf(requestsIn(documentName, queries), perDocument).stream())
                .toList();
    }

    private List<String> documentsToSplit(String query) {
        if (!properties.splitByDocument()) {
            return List.of();
        }

        return documentCatalog.mentionedIn(query);
    }

    private List<Document> bestOf(List<SearchRequest> requests, int limit) {
        return requests.stream()
                .flatMap(request -> vectorStore.similaritySearch(request).stream())
                .collect(Collectors.toMap(Document::getId, Function.identity(), BinaryOperator.maxBy(BY_SCORE)))
                .values()
                .stream()
                .sorted(BY_SCORE.reversed())
                .limit(limit)
                .toList();
    }

    private List<SearchRequest> requests(List<String> queries) {
        return queries.stream()
                .map(query -> request(query).build())
                .toList();
    }

    private List<SearchRequest> requestsIn(String documentName, List<String> queries) {
        Filter.Expression sameDocument = new FilterExpressionBuilder()
                .eq("documento", documentName)
                .build();

        return queries.stream()
                .map(query -> request(query).filterExpression(sameDocument).build())
                .toList();
    }

    private SearchRequest.Builder request(String query) {
        return SearchRequest.builder()
                .query(query)
                .topK(properties.perQuery())
                .similarityThreshold(0.45);
    }

    private List<String> expandQueries(String query) {
        if (properties.maxExpansions() == 0) {
            return List.of(query);
        }

        return Stream.concat(Stream.of(query), askAlternatives(query))
                .distinct()
                .limit(properties.maxExpansions() + 1L)
                .toList();
    }

    private Stream<String> askAlternatives(String query) {
        return transformerChatClient.prompt()
                .user(queryExpansionTemplate.render(Map.of("query", query)))
                .advisors(advisors -> advisors.param(RagStep.PARAM, RagStep.EXPAND_SEARCH))
                .call()
                .content()
                .lines()
                .map(String::trim)
                .filter(line -> !line.isBlank());
    }

}
