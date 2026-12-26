-- Forgiving search: every word of the query matches on its own, as a prefix, with typing mistakes, or through the
-- category and the place of the listing (resolved by the application). Additive only: the previous version keeps
-- reading search_vector and its indexes, which stay until a later version removes them.

-- Trusted extension (levenshtein_less_equal): the owner of the database may create it without being superuser.
CREATE EXTENSION IF NOT EXISTS fuzzystrmatch;

-- The text searched word by word: title, brand and model (weight A), description (weight B). The brand and the model
-- are often missing from the title of a car ("Golf 7" with the brand Volkswagen).
ALTER TABLE listings ADD COLUMN search_document tsvector GENERATED ALWAYS AS (
    setweight(to_tsvector('simple'::regconfig, coalesce(soukly_normalize(title), '')), 'A')
    || setweight(to_tsvector('simple'::regconfig, coalesce(soukly_normalize(attributes ->> 'brand'), '')), 'A')
    || setweight(to_tsvector('simple'::regconfig, coalesce(soukly_normalize(attributes ->> 'model'), '')), 'A')
    || setweight(to_tsvector('simple'::regconfig, coalesce(soukly_normalize(description), '')), 'B')) STORED;

CREATE INDEX listings_search_document_idx ON listings USING gin (search_document) WHERE status = 'PUBLISHED';

-- Words of the published listings, the dictionary of the typing mistakes: a word of the query with one or two wrong
-- letters is corrected into the words of this list. Refreshed by the service every few minutes (SearchTermsRefresh);
-- until then a new word is still found exactly and by prefix.
CREATE MATERIALIZED VIEW search_terms AS
    SELECT word AS term, ndoc AS listings
    FROM ts_stat($$SELECT search_document FROM public.listings WHERE status = 'PUBLISHED'$$)
    -- Schema-qualified: CREATE and REFRESH run the inner query with a restricted search_path
    -- Numbers are never corrected ("2018" is not a typing mistake of "2019")
    WHERE word !~ '[0-9]' AND length(word) BETWEEN 3 AND 40;

-- Needed by REFRESH MATERIALIZED VIEW CONCURRENTLY (the search keeps reading the list during a refresh)
CREATE UNIQUE INDEX search_terms_term_key ON search_terms (term);
CREATE INDEX search_terms_length_idx ON search_terms (length(term));
