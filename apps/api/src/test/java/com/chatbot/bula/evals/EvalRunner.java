package com.chatbot.bula.evals;

import com.chatbot.bula.rag.LegalReferences;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class EvalRunner {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final LegalReferences legalReferences;

    public EvalRunner(ApplicationContext context) {
        this.chatClient = context.getBean("chatClient", ChatClient.class);
        this.chatMemory = context.getBean(ChatMemory.class);
        this.legalReferences = context.getBean(LegalReferences.class);
    }

    public EvalResult run(EvalCase evalCase, int repetition) {
        String conversationId = UUID.randomUUID().toString();
        Instant start = Instant.now();

        ChatClientResponse response = chatClient.prompt()
                .user(evalCase.question())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .chatClientResponse();

        chatMemory.clear(conversationId);

        String answer = response.chatResponse()
                .getResult()
                .getOutput()
                .getText();

        return new EvalResult(evalCase, repetition, sourcesOf(response), answer, Duration.between(start, Instant.now()));
    }

    @SuppressWarnings("unchecked")
    private List<String> sourcesOf(ChatClientResponse response) {
        List<Document> documents = (List<Document>) response.context()
                .get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);

        return documents.stream()
                .map(document -> legalReferences.documentName(document) + "|" + legalReferences.article(document))
                .toList();
    }

}
