CREATE TABLE chats (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE spring_ai_chat_memory (
    sequence_id BIGINT NOT NULL,
    conversation_id VARCHAR(36) NOT NULL,
    content TEXT NOT NULL,
    type VARCHAR(10) NOT NULL CHECK (type IN ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL')),
    "timestamp" TIMESTAMP NOT NULL,
    PRIMARY KEY (conversation_id, sequence_id)
);

CREATE INDEX idx_chat_memory_conv_seq ON spring_ai_chat_memory (conversation_id, sequence_id);

CREATE FUNCTION delete_chat_memory() RETURNS TRIGGER AS $$
BEGIN
    DELETE FROM spring_ai_chat_memory m
    USING deleted_chats d
    WHERE m.conversation_id = d.id::text;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_delete_chat_memory
AFTER DELETE ON chats
REFERENCING OLD TABLE AS deleted_chats
FOR EACH STATEMENT
EXECUTE FUNCTION delete_chat_memory();
