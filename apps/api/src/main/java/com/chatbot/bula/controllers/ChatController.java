package com.chatbot.bula.controllers;

import com.chatbot.bula.domains.chat.ChatService;
import com.chatbot.bula.domains.chat.dtos.ChatRequest;
import com.chatbot.bula.domains.chat.dtos.ChatResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ResponseEntity<ChatResponse> create(@RequestBody @Valid ChatRequest request) {
        ChatResponse chat = chatService.create(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(chat);
    }


    @GetMapping("/{chatId}")
    public ResponseEntity<ChatResponse> get(@PathVariable UUID chatId) {
        ChatResponse chat = chatService.get(chatId);

        return ResponseEntity.ok(chat);
    }

    @GetMapping()
    public ResponseEntity<Page<ChatResponse>> list(@PageableDefault(size = 5, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<ChatResponse> chats = chatService.list(pageable);

        return ResponseEntity.ok(chats);
    }

}
