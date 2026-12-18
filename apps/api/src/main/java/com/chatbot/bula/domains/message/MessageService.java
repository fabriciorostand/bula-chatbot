package com.chatbot.bula.domains.message;

import com.chatbot.bula.domains.chat.ChatEntity;
import com.chatbot.bula.domains.chat.ChatRequestContext;
import com.chatbot.bula.domains.chat.ChatRequestObservation;
import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.message.dtos.FirstMessageResult;
import com.chatbot.bula.domains.message.dtos.MessageRequest;
import com.chatbot.bula.domains.message.dtos.MessageResponse;
import com.chatbot.bula.domains.message.dtos.MessageHistoryResponse;
import com.chatbot.bula.mappers.MessageMapper;
import com.chatbot.bula.rag.LegalReferences;
import io.micrometer.observation.Observation;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final ChatClient chatClient;
    private final ChatService chatService;
    private final MessageRepository messageRepository;
    private final MessageMapper messageMapper;
    private final ChatRequestObservation chatRequestObservation;
    private final LegalReferences legalReferences;

    public Flux<MessageResponse> sendMessage(UUID chatId, MessageRequest request) {
        ChatRequestContext context = new ChatRequestContext(request.message());
        Observation chatRequest = chatRequestObservation.start(context);

        Flux<MessageResponse> stream = chatRequestObservation.beforeStream(chatRequest, () -> continueChat(chatId, context));

        return chatRequestObservation.untilStreamEnds(chatRequest, stream);
    }

    public FirstMessageResult sendFirstMessage(MessageRequest request) {
        ChatRequestContext context = new ChatRequestContext(request.message());
        Observation chatRequest = chatRequestObservation.start(context);

        FirstMessageResult result = chatRequestObservation.beforeStream(chatRequest, () -> startChat(context));

        return new FirstMessageResult(result.chatId(), chatRequestObservation.untilStreamEnds(chatRequest, result.stream()));
    }

    private Flux<MessageResponse> continueChat(UUID chatId, ChatRequestContext context) {
        ChatEntity chat = chatService.findById(chatId);
        context.setChatId(chat.getId());

        saveMessage(chat, MessageSender.USER, context.getQuestion());

        return askAssistant(chat, context);
    }

    private FirstMessageResult startChat(ChatRequestContext context) {
        String title = chatService.generateTitle(context.getQuestion());
        ChatEntity chat = chatService.save(title);
        context.setChatId(chat.getId());

        saveMessage(chat, MessageSender.USER, context.getQuestion());

        Flux<MessageResponse> stream = askAssistant(chat, context);

        return new FirstMessageResult(chat.getId(), stream);
    }

    private Flux<MessageResponse> askAssistant(ChatEntity chat, ChatRequestContext context) {
        Flux<ChatClientResponse> responses = chatClient.prompt()
                .user(context.getQuestion())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, chat.getId().toString()))
                .stream()
                .chatClientResponse();

        StringBuilder reply = context.getAnswer();

        return responses
                .doOnNext(response -> context.setDocuments(documentsOf(response)))
                .map(this::tokenOf)
                .filter(token -> !token.isEmpty())
                .doOnNext(reply::append)
                .doOnComplete(() ->  saveAssistantAnswer(chat, reply))
                .map(token -> new MessageResponse(token, List.of(), false))
                .concatWith(Mono.fromSupplier(() -> new MessageResponse("", legalReferences.citations(context.getDocuments()), true)));
    }

    @SuppressWarnings("unchecked")
    private List<Document> documentsOf(ChatClientResponse response) {
        return (List<Document>) response.context()
                .get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
    }

    private String tokenOf(ChatClientResponse response) {
        return Optional.ofNullable(response.chatResponse())
                .map(ChatResponse::getResult)
                .map(Generation::getOutput)
                .map(AssistantMessage::getText)
                .orElse("");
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
