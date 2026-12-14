package com.chatbot.bula.controllers;

import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.chat.dtos.CreateChatResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ResponseEntity<CreateChatResponse> createChat() {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(chatService.createChat());
    }

}
