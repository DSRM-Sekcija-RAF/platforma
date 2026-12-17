-- T08, §6.5. owner_id i user_id su reference na Users bez FK preko granice modula.
CREATE TABLE guild.guild (
    id uuid PRIMARY KEY,
    name text NOT NULL,
    owner_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE guild.member (
    guild_id uuid NOT NULL REFERENCES guild.guild (id),
    user_id uuid NOT NULL,
    status text NOT NULL CHECK (status IN ('active', 'left')),
    joined_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (guild_id, user_id)
);

CREATE INDEX guild_member_user_id_idx ON guild.member (user_id);

CREATE TABLE guild.role (
    id uuid PRIMARY KEY,
    guild_id uuid NOT NULL REFERENCES guild.guild (id),
    name text NOT NULL,
    permissions bigint NOT NULL,
    is_default boolean NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (guild_id, name),
    UNIQUE (guild_id, id)
);

CREATE TABLE guild.member_role (
    guild_id uuid NOT NULL,
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (guild_id, user_id, role_id),
    FOREIGN KEY (guild_id, user_id) REFERENCES guild.member (guild_id, user_id),
    FOREIGN KEY (guild_id, role_id) REFERENCES guild.role (guild_id, id)
);

CREATE TABLE guild.channel (
    id uuid PRIMARY KEY,
    guild_id uuid NOT NULL REFERENCES guild.guild (id),
    type text NOT NULL CHECK (type = 'text'),
    name text NOT NULL,
    position integer NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
