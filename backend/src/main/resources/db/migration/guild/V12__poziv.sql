-- T09, §6.5. created_by je referenca na Users bez FK preko granice modula (§6.9).
-- ON DELETE CASCADE: pozivi nestaju sa zajednicom, pa brisanje zajednice (T10, #28) ne mora da zna za ovu tabelu.
-- Ostali FK u šemi guild ostaju bez kaskade.
CREATE TABLE guild.invite (
    code text PRIMARY KEY,
    guild_id uuid NOT NULL REFERENCES guild.guild (id) ON DELETE CASCADE,
    created_by uuid NOT NULL,
    expires_at timestamptz,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX guild_invite_guild_id_idx ON guild.invite (guild_id);
