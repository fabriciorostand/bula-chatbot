package com.chatbot.bula.controllers;

import com.chatbot.bula.domains.message.MessageService;
import com.chatbot.bula.domains.message.dtos.FirstMessageResult;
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
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @PostMapping(value = "/first-message", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<MessageResponse>> sendFirstMessage(
            @RequestBody @Valid MessageRequest request) {
        FirstMessageResult result = messageService.sendFirstMessage(request);

        return ResponseEntity.ok()
                .header("X-Chat-Id", result.chatId().toString())
                .body(result.stream());
    }

    @PostMapping(value = "/{chatId}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<MessageResponse> sendMessage(
            @PathVariable UUID chatId,
            @RequestBody @Valid MessageRequest request) {
        return messageService.sendMessage(chatId, request);
    }

    @GetMapping("/{chatId}/messages")
    public ResponseEntity<Page<MessageHistoryResponse>> getMessages(@PathVariable UUID chatId, @PageableDefault(size = 20, sort = "sentAt", direction = Sort.Direction.ASC) Pageable pageable) {
        Page<MessageHistoryResponse> messages = messageService.getHistoryByChat(chatId, pageable);

        return ResponseEntity.ok(messages);
    }

}
