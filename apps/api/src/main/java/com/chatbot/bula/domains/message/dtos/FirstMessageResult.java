package com.chatbot.bula.domains.message.dtos;

import reactor.core.publisher.Flux;

import java.util.UUID;

public record FirstMessageResult(

        UUID chatId,
        Flux<MessageResponse> stream

) {
}
