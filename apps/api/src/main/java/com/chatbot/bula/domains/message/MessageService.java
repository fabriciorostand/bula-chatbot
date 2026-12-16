package com.chatbot.bula.domains.message;

import com.chatbot.bula.domains.chat.ChatEntity;
import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.message.dtos.FirstMessageResult;
import com.chatbot.bula.domains.message.dtos.MessageRequest;
import com.chatbot.bula.domains.message.dtos.MessageResponse;
import com.chatbot.bula.domains.message.dtos.MessageHistoryResponse;
import com.chatbot.bula.mappers.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final ChatClient chatClient;
    private final ChatService chatService;
    private final MessageRepository messageRepository;
    private final MessageMapper messageMapper;

    public Flux<MessageResponse> sendMessage(UUID chatId, MessageRequest request) {
        ChatEntity chat = chatService.findById(chatId);

        saveMessage(chat, MessageSender.USER, request.message());

        return askAssistant(chat, request.message());
    }

    public FirstMessageResult sendFirstMessage(MessageRequest request) {
        String title = chatService.generateTitle(request.message());
        ChatEntity chat = chatService.save(title);

        saveMessage(chat, MessageSender.USER, request.message());

        Flux<MessageResponse> stream = askAssistant(chat, request.message());

        return new FirstMessageResult(chat.getId(), stream);
    }

    private Flux<MessageResponse> askAssistant(ChatEntity chat, String userMessage) {
        Flux<String> tokens = chatClient.prompt()
                .user(userMessage)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, chat.getId().toString()))
                .stream()
                .content();

        StringBuilder reply = new StringBuilder();

        return tokens
                .doOnNext(reply::append)
                .doOnComplete(() ->  saveAssistantAnswer(chat, reply))
                .map(token -> new MessageResponse(token, List.of(), false))
                .concatWithValues(new MessageResponse("", List.of(), true));
    }

    private void saveAssistantAnswer(ChatEntity chat, StringBuilder reply) {
        if (reply.isEmpty()) {
            return;
        }

        saveMessage(chat, MessageSender.ASSISTANT, reply.toString());
    }

    @Transactional(readOnly = true)
    public Page<MessageHistoryResponse> getHistoryByChat(UUID chatId, Pageable pageable) {
        chatService.findById(chatId);

        return messageRepository.findAllByChatId(chatId, pageable)
                .map(messageMapper::toResponse);
    }

    private void saveMessage(ChatEntity chat, MessageSender sender, String content) {
        MessageEntity entity = messageMapper.toEntity(chat, sender, content);

        messageRepository.save(entity);
    }

}
