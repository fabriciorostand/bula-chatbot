CREATE TABLE vector_store_provisions (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    vector_store_id UUID NOT NULL REFERENCES vector_store(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    metadata JSON NOT NULL,
    embedding VECTOR(1024) NOT NULL
);

CREATE INDEX idx_vector_store_provisions_vector_store_id ON vector_store_provisions (vector_store_id);

CREATE INDEX idx_vector_store_provisions_embedding ON vector_store_provisions USING HNSW (embedding vector_cosine_ops);
