CREATE TABLE IF NOT EXISTS apod (
    date DATE PRIMARY KEY,
    title TEXT,
    credit TEXT,
    explanation TEXT,
    hdurl TEXT,
    service_version VARCHAR(32),
    copyright TEXT,
    media_type VARCHAR(32),
    url TEXT,
    search_vector TSVECTOR GENERATED ALWAYS AS (
        to_tsvector('english', coalesce(title, '') || ' ' || coalesce(explanation, ''))
    ) STORED
);

CREATE INDEX IF NOT EXISTS idx_apod_search_vector ON apod USING GIN (search_vector);
