package com.chatbot.bula.domains.chat.dtos;

import java.time.Instant;
import java.util.UUID;

public record CreateChatResponse(

        UUID chatId,
        Instant createdAt

) {
}
