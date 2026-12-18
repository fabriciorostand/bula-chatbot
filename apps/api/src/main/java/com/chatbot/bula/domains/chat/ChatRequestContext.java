package com.chatbot.bula.domains.chat;

import io.micrometer.observation.Observation;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@RequiredArgsConstructor
public class ChatRequestContext extends Observation.Context {

    private final String question;
    private final StringBuilder answer = new StringBuilder();
    private UUID chatId;
    private List<Document> documents = List.of();

}
