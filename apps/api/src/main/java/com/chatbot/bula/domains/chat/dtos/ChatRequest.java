package com.chatbot.bula.domains.chat.dtos;

import jakarta.validation.constraints.NotBlank;

public record ChatRequest(

        @NotBlank(message = "O título não pode estar vazio")
        String title

) {
}
