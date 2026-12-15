-- T13a · §6.2, §6.6 i §6.13. Gornju granicu proverava upis koji čita channel_state.
CREATE TABLE message.read_state (
  user_id       uuid NOT NULL,
  channel_id    uuid NOT NULL,
  guild_id      uuid NOT NULL,
  last_read_seq bigint NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now(),
  updated_at    timestamptz NOT NULL DEFAULT now(),

  CONSTRAINT read_state_pk PRIMARY KEY (user_id, channel_id),
  CONSTRAINT read_state_channel_fk FOREIGN KEY (channel_id)
    REFERENCES message.channel_state (channel_id),
  CONSTRAINT read_state_seq_check CHECK (last_read_seq >= 0)
);
