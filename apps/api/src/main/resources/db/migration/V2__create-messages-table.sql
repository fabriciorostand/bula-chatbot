CREATE TABLE messages (
    id UUID PRIMARY KEY,
    chat_id UUID NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
    sender VARCHAR(15) CHECK (sender IN ('USER', 'ASSISTANT')),
    content TEXT NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_messages_chat_id_sent_at ON messages (chat_id, sent_at);
