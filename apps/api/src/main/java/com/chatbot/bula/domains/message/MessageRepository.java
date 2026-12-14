package com.chatbot.bula.domains.message;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<MessageEntity, UUID> {
    List<MessageEntity> findAllByChatIdOrderBySentAtAsc(UUID chatId);
    Page<MessageEntity> findAllByChatId(UUID chatId, Pageable pageable);
}
