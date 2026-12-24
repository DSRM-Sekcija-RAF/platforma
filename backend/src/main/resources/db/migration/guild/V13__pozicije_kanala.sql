-- T10: kanal uvek ima nenegativnu poziciju, čak i pri direktnom upisu.
ALTER TABLE guild.channel ADD CONSTRAINT channel_position_nonnegative CHECK (position >= 0);

-- EXCLUDE, za razliku od UNIQUE, dozvoljava promenu pozicije dok slanje drži FOR KEY SHARE.
-- Tokom pomeranja pozicije se smeju preklapati samo do potvrde transakcije.
ALTER TABLE guild.channel ADD CONSTRAINT channel_guild_position_excl
    EXCLUDE USING btree (guild_id WITH =, position WITH =) DEFERRABLE INITIALLY DEFERRED;
