package com.chatbot.bula.configs;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class AiConfig {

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
                        .model("qwen2.5:3b")
                        .temperature(0.0)
                        .seed(42)
                        .numPredict(80));

        RewriteQueryTransformer rewrite = RewriteQueryTransformer.builder()
                .chatClientBuilder(transformerClient)
                .targetSearchSystem("base de conhecimento sobre a Lei nº 14.133/2021 (licitações e contratos)")
                .promptTemplate(new PromptTemplate("""
                        Reescreva a consulta para buscar na {target}.
                        Responda somente com a consulta reescrita, em português, incluindo
                        lei, artigo e termos técnicos quando ajudarem a busca.
                        Consulta original: {query}
                        Consulta reescrita:"""))
                .build();

        DocumentPostProcessor articleFilter = (query, documents) -> {
            if (documents.size() < 3) {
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

        RetrievalAugmentationAdvisor ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewrite)
                .documentPostProcessors(articleFilter)
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(6)
                        .similarityThreshold(0.45)
                        .build())
                .build();

        return builder
                .defaultSystem(SystemPrompt)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        ragAdvisor
                )
                .build();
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
