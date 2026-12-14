package com.chatbot.bula.domains.message.dtos;

import java.util.List;

public record MessageResponse(

        String content,
        List<String> sources,
        boolean done

) {
}
