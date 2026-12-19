package com.chatbot.bula.evals;

import com.chatbot.bula.domains.chat.ChatRequestContext;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public class ChatRequests implements ObservationHandler<ChatRequestContext> {

    private final List<ChatRequestContext> started = new CopyOnWriteArrayList<>();

    @Override
    public void onStart(ChatRequestContext chatRequest) {
        started.add(chatRequest);
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ChatRequestContext;
    }

    public List<Document> passagesOf(UUID chatId) {
        ChatRequestContext chatRequest = started.stream()
                .filter(request -> chatId.equals(request.getChatId()))
                .findFirst()
                .orElseThrow();

        started.remove(chatRequest);

        return chatRequest.getDocuments();
    }

}
