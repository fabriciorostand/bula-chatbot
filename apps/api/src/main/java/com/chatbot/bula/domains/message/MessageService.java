package com.chatbot.bula.domains.message;

import com.chatbot.bula.domains.chat.ChatEntity;
import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.message.dtos.MessageRequest;
import com.chatbot.bula.domains.message.dtos.MessageResponse;
import com.chatbot.bula.domains.message.dtos.MessageHistoryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final ChatClient chatClient;
    private final ChatService chatService;
    private final MessageRepository messageRepository;

    public Flux<MessageResponse> sendMessage(UUID chatId, MessageRequest request) {
        ChatEntity chat = chatService.findEntityById(chatId);

        saveMessage(chat, MessageSender.USER, request.message());

        StringBuilder fullAssistantResponse = new StringBuilder();

        return chatClient.prompt()
                .user(request.message() + " /no_think")
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, chatId.toString()))
                .stream()
                .content()
                .doOnNext(fullAssistantResponse::append)
                .doOnComplete(() -> {
                    if (!fullAssistantResponse.isEmpty()) {
                        saveMessage(chat, MessageSender.ASSISTANT, fullAssistantResponse.toString());
                    }
                })
                .map(token -> new MessageResponse(token, List.of(), false))
                .concatWithValues(new MessageResponse("", List.of(), true));
    }

    @Transactional(readOnly = true)
    public Page<MessageHistoryResponse> getHistoryByChat(UUID chatId, Pageable pageable) {
        chatService.findEntityById(chatId);

        return messageRepository.findAllByChatId(chatId, pageable)
                .map(m -> new MessageHistoryResponse(
                        m.getId(),
                        m.getSender(),
                        m.getContent(),
                        m.getSentAt()
                ));
    }

    private void saveMessage(ChatEntity chat, MessageSender sender, String content) {
        MessageEntity entity = new MessageEntity();
        entity.setChat(chat);
        entity.setSender(sender);
        entity.setContent(content);
        entity.setSentAt(Instant.now());
        messageRepository.save(entity);
    }

}
