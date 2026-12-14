package com.chatbot.bula.domains.chat;

import com.chatbot.bula.domains.chat.dtos.CreateChatResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatRepository chatRepository;

    public CreateChatResponse createChat() {
        ChatEntity saved = chatRepository.save(new ChatEntity());
        return new CreateChatResponse(saved.getId(), saved.getCreatedAt());
    }

    public ChatEntity findEntityById(UUID chatId) {
        return chatRepository.findById(chatId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat não encontrado"));
    }

}
