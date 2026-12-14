package com.chatbot.bula.domains.message.dtos;

import jakarta.validation.constraints.NotBlank;

public record MessageRequest(

        @NotBlank(message = "A mensagem não pode estar vazia")
        String message

) {
}
