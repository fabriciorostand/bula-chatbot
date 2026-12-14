package com.chatbot.bula.controllers;

import com.chatbot.bula.domains.message.MessageService;
import com.chatbot.bula.domains.message.dtos.MessageRequest;
import com.chatbot.bula.domains.message.dtos.MessageResponse;
import com.chatbot.bula.domains.message.dtos.MessageHistoryResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.UUID;

@RestController
@RequestMapping("/api/chats/{chatId}/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<MessageResponse> sendMessage(
            @PathVariable UUID chatId,
            @RequestBody @Valid MessageRequest request) {
        return messageService.sendMessage(chatId, request);
    }

    @GetMapping
    public ResponseEntity<Page<MessageHistoryResponse>> getMessages(@PathVariable UUID chatId, @PageableDefault(size = 20, sort = "sentAt", direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(messageService.getHistoryByChat(chatId, pageable));
    }

}
