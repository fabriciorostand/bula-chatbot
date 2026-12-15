package com.chatbot.bula.configs;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.generation.augmentation.QueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Value("classpath:prompts/system-prompt.st")
    private Resource SystemPrompt;

    @Bean
    public ChatMemory chatMemory(JdbcChatMemoryRepository repository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(15)
                .build();
    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder, ChatMemory chatMemory, VectorStore vectorStore) {
        ChatClient.Builder transformerClient = builder.build().mutate()
                .defaultOptions(OllamaChatOptions.builder()
                        .model("qwen2.5:3b-instruct")
                        .temperature(0.0)
                        .seed(42)
                        .numPredict(160));

        CompressionQueryTransformer compression = CompressionQueryTransformer.builder()
                .chatClientBuilder(transformerClient)
                .promptTemplate(new PromptTemplate("""
                        A partir do histórico da conversa e da pergunta atual de acompanhamento, reescreva uma
                        consulta autônoma, completa e específica para buscar na Lei nº 14.133/2021 e na
                        Instrução Normativa SEGES/ME nº 67/2021.
                        - Resolva pronomes e referências ao histórico (ela, dela, isso, esse) pelo assunto do histórico.
                        - Responda somente com a consulta reescrita, em uma única linha, sem explicação e sem repetir estas instruções.
                        - Inclua norma, artigo e termos técnicos úteis à busca; se a pergunta envolver processo,
                          procedimento ou etapas, inclua: procedimento, instrução, divulgação, proposta, lances,
                          julgamento, habilitação, adjudicação, homologação.
                        - Se o histórico não alterar a pergunta, reescreva-a mantendo o sentido, acrescentando a
                          Lei nº 14.133/2021 quando ajudar.

                        Exemplo:
                        Histórico:
                        USER: O que é uma dispensa eletrônica?
                        ASSISTANT: É a contratação direta na forma eletrônica, nos termos da Lei nº 14.133/2021.
                        Pergunta atual: Como o processo dela ocorre? Já que não é uma licitação tradicional
                        Consulta autônoma: procedimento da dispensa de licitação na forma eletrônica Lei nº 14.133/2021 Instrução Normativa SEGES/ME nº 67/2021 etapas instrução divulgação proposta lances julgamento habilitação adjudicação homologação

                        Histórico da conversa:
                        {history}

                        Pergunta atual:
                        {query}

                        Consulta autônoma:"""))
                .build();

        QueryTransformer rewrite = query -> {
            Query compressed = compression.transform(
                    query.mutate().text(cleanQuery(query.text())).build());
            String candidate = firstLine(compressed.text());
            if (isUsableRewrite(candidate)) {
                log.debug("RAG rewrite historySize={} candidate=[{}]", query.history().size(), candidate);
                return query.mutate().text(candidate).build();
            }
            String fallback = contextualFallback(query);
            log.debug("RAG rewrite REJEITADA historySize={} candidate=[{}] fallback=[{}]",
                    query.history().size(), candidate, fallback);
            return query.mutate().text(fallback).build();
        };

        DocumentPostProcessor articleFilter = (query, documents) -> {
            if (documents.size() < 3 || needsBroaderContext(query.text())) {
                return documents;
            }
            Map<String, List<Document>> groups = new LinkedHashMap<>();
            List<Document> withoutArticle = new ArrayList<>();
            for (Document document : documents) {
                String article = metadata(document, "artigo", "");
                if (article.isBlank()) {
                    withoutArticle.add(document);
                } else {
                    String key = metadata(document, "documento", metadata(document, "source", "")) + "|" + article;
                    groups.computeIfAbsent(key, k -> new ArrayList<>()).add(document);
                }
            }
            String bestKey = null;
            int bestQuantity = -1;
            double bestScore = -1.0;
            int bestFirstIndex = Integer.MAX_VALUE;
            for (Map.Entry<String, List<Document>> group : groups.entrySet()) {
                int quantity = group.getValue().size();
                double highScore = group.getValue().stream()
                        .mapToDouble(document -> document.getScore() == null ? -1.0 : document.getScore())
                        .max().orElse(-1.0);
                int firstIndex = documents.indexOf(group.getValue().get(0));
                boolean best = quantity > bestQuantity
                        || (quantity == bestQuantity && highScore > bestScore)
                        || (quantity == bestQuantity && highScore == bestScore
                                && firstIndex < bestFirstIndex);
                if (best) {
                    bestKey = group.getKey();
                    bestQuantity = quantity;
                    bestScore = highScore;
                    bestFirstIndex = firstIndex;
                }
            }
            if (bestKey == null || bestQuantity < 3 || bestQuantity * 2 < documents.size()) {
                return documents;
            }
            List<Document> filtered = new ArrayList<>(groups.get(bestKey));
            filtered.sort(Comparator
                    .comparing((Document d) -> metadata(d, "documento", metadata(d, "source", "")))
                    .thenComparingInt(d -> metadataInt(d, "page"))
                    .thenComparingInt(d -> metadataInt(d, "chunk")));
            filtered.addAll(withoutArticle);
            return filtered;
        };

        DocumentRetriever retriever = query -> {
            int topK = needsBroaderContext(query.text()) ? 12 : 6;
            List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
                    .query(query.text())
                    .topK(topK)
                    .similarityThreshold(0.45)
                    .build());
            log.debug("RAG retrieve topK={} query=[{}] docs={}", topK, query.text(),
                    documents.stream()
                            .map(d -> metadata(d, "documento", metadata(d, "source", ""))
                                    + "|art" + metadata(d, "artigo", "?")
                                    + "|chunk" + metadata(d, "chunk", "?")
                                    + "|score=" + d.getScore())
                            .toList());
            return documents;
        };

        QueryAugmenter queryAugmenter = ContextualQueryAugmenter.builder()
                .allowEmptyContext(true)
                .promptTemplate(new PromptTemplate("""
                        Informações de contexto recuperadas da base (Lei nº 14.133/2021 e documentos correlatos):

                        ---------------------
                        {context}
                        ---------------------

                        Com base exclusivamente nas informações acima, responda à pergunta. Você pode combinar
                        informações de vários trechos e artigos diferentes quando eles descreverem etapas
                        complementares de um mesmo processo ou instituto; nesse caso, organize a resposta na
                        ordem em que as etapas ocorrem e cite o artigo de cada trecho. Resuma com suas próprias
                        palavras, em tópicos curtos (uma etapa ou ponto por tópico), sem transcrever artigos
                        inteiros. Se parte da resposta estiver nos trechos e parte não, responda a parte que
                        estiver nos trechos e indique claramente o que não foi localizado. Nunca responda apenas
                        que não sabe ou não conhece sem antes apresentar o que os trechos informam sobre o tema.

                        Pergunta: {query}

                        Resposta:"""))
                .build();

        RetrievalAugmentationAdvisor ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewrite)
                .documentPostProcessors(articleFilter)
                .documentRetriever(retriever)
                .queryAugmenter(queryAugmenter)
                .build();

        return builder
                .defaultSystem(SystemPrompt)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        ragAdvisor
                )
                .build();
    }

    private static String cleanQuery(String text) {
        return text == null ? "" : text.replaceAll("\\s*/no_think\\s*$", "").trim();
    }

    private static String firstLine(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .findFirst()
                .map(line -> line
                        .replaceAll("(?i)^consulta autônoma:\\s*", "")
                        .replaceAll("(?i)^consulta reescrita:\\s*", "")
                        .replaceAll("^\"|\"$", "")
                        .trim())
                .orElse("");
    }

    private static boolean isUsableRewrite(String candidate) {
        if (candidate == null || candidate.length() < 15 || candidate.length() > 300
                || candidate.endsWith(":")) {
            return false;
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        return !lower.contains("consulta original")
                && !lower.contains("não incluía")
                && !lower.contains("não estava relacionada")
                && !lower.contains("seria:")
                && !lower.contains("consulta reescrita")
                && !lower.contains("histórico")
                && !lower.contains("pergunta atual")
                && !lower.contains("{history}")
                && !lower.contains("{query}");
    }

    private static String contextualFallback(Query query) {
        String current = cleanQuery(query.text());
        boolean anaphoric = current.matches("(?i).*\\b(ela|dele|dela|delas|deles|isso|esse|essa|esses|essas|desse|dessa|disso|nele|nela)\\b.*")
                || current.split("\\s+").length <= 5;
        if (!anaphoric) {
            return current;
        }
        List<Message> history = query.history();
        for (int i = history.size() - 1; i >= 0; i--) {
            Message message = history.get(i);
            if (message.getMessageType() != MessageType.USER) {
                continue;
            }
            String previous = cleanQuery(message.getText());
            if (!previous.isBlank() && !previous.equals(current)) {
                return previous + " " + current;
            }
        }
        return current;
    }

    private static boolean needsBroaderContext(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("processo")
                || lower.contains("procedimento")
                || lower.contains("etapa")
                || lower.contains("fase")
                || lower.contains("diferença")
                || lower.contains("diferenca")
                || lower.contains("compar")
                || lower.contains("como ocorre")
                || lower.contains("como funciona")
                || lower.contains("passos");
    }

    private static String metadata(Document document, String key, String standard) {
        Object value = document.getMetadata().get(key);
        return value == null ? standard : String.valueOf(value);
    }

    private static int metadataInt(Document document, String key) {
        Object value = document.getMetadata().get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (RuntimeException e) {
            return 0;
        }
    }

}
