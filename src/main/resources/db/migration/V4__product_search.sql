CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX product_name_en_trgm_idx
    ON product USING gin (lower(normalize(name_en, NFC)) gin_trgm_ops) WHERE active;

CREATE FUNCTION catalog_name_grams(input text) RETURNS text[]
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    AS $$
        SELECT ARRAY(
            SELECT DISTINCT substring(value FROM offset_position FOR 3)
            FROM (SELECT lower(normalize(input, NFC)) AS value) normalized
            CROSS JOIN LATERAL generate_series(1, length(value) - 2) AS offsets(offset_position)
        )
    $$;

CREATE INDEX product_name_km_grams_idx
    ON product USING gin (catalog_name_grams(name_en || ' ' || name_km)) WHERE active;

CREATE INDEX product_active_slug_idx ON product (slug) WHERE active;
