package com.chatbot.bula.configs;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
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

        RetrievalAugmentationAdvisor ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewrite)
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

}
