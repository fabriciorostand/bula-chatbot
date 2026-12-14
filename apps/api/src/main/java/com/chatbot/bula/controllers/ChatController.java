package com.chatbot.bula.controllers;

import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.chat.dtos.CreateChatResponse;
import com.chatbot.bula.domains.chat.dtos.MessageRequest;
import com.chatbot.bula.domains.chat.dtos.MessageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.UUID;

@RestController
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ResponseEntity<CreateChatResponse> createChat() {
        CreateChatResponse response = chatService.createChat();
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping(value = "/{chatId}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<MessageResponse> sendMessage(@PathVariable UUID chatId, @RequestBody @Valid MessageRequest request) {
        return chatService.streamResponse(chatId, request);
    }

}
