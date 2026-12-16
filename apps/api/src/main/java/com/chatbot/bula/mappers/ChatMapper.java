package com.chatbot.bula.mappers;

import com.chatbot.bula.domains.chat.ChatEntity;
import com.chatbot.bula.domains.chat.dtos.ChatRequest;
import com.chatbot.bula.domains.chat.dtos.ChatResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChatMapper {

    ChatEntity toEntity(ChatRequest request);

    @Mapping(target = "chatId", source = "id")
    ChatResponse toResponse(ChatEntity entity);

}
