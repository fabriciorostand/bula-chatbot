package com.chatbot.bula.domains.message.dtos;

import com.chatbot.bula.domains.message.MessageSender;

import java.time.Instant;
import java.util.UUID;

public record MessageHistoryResponse(

        UUID id,
        MessageSender sender,
        String content,
        Instant sentAt

) {
}
