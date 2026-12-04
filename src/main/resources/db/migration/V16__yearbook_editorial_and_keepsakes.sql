ALTER TABLE team ADD COLUMN yearbook_editorial jsonb;

CREATE TABLE yearbook_keepsake_page (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES team_member(id),
    title text NOT NULL,
    body text NOT NULL,
    photo bytea,
    photo_type text,
    created_at timestamptz NOT NULL,
    updated_at timestamptz,
    deleted_at timestamptz
);

CREATE INDEX yearbook_keepsake_page_owner_idx ON yearbook_keepsake_page (owner_id, created_at, id);
