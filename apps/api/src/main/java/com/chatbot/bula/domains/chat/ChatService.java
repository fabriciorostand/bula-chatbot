package com.chatbot.bula.domains.chat;

import com.chatbot.bula.domains.chat.dtos.CreateChatResponse;
import com.chatbot.bula.domains.chat.dtos.MessageRequest;
import com.chatbot.bula.domains.chat.dtos.MessageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatClient chatClient;

    public CreateChatResponse createChat() {
        UUID chatId = UUID.randomUUID();
        return new CreateChatResponse(chatId, Instant.now());
    }

    public Flux<MessageResponse> streamResponse(UUID chatId, MessageRequest request) {
        return chatClient.prompt()
                .user(request.message() + " /no_think")
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, chatId.toString()))
                .stream()
                .content()
                .map(token -> new MessageResponse(token, List.of(), false))
                .concatWithValues(new MessageResponse("", List.of(), true));
    }

}
