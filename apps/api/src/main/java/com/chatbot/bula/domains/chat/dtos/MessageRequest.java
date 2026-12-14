package com.chatbot.bula.domains.chat.dtos;

import jakarta.validation.constraints.NotBlank;

public record MessageRequest(

        @NotBlank(message = "A mensagem não pode estar vazia")
        String message

) {
}
