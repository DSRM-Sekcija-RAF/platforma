package rs.raf.dsrm.guild

/**
 * Tipizirane greške Guild modula (MVP_arhitektura §9.2). Moduli bacaju samo ove tipove, a `api` sloj ih prevodi u
 * HTTP po katalogu §9.3.
 */

/** Pozivalac nije aktivan član zajednice ili nema dozvolu za radnju → 403 `forbidden`. */
class Forbidden : RuntimeException("forbidden")

/** Zajednica ne postoji (§7.2 „Uklanjanje člana”, T10b) → 404 `guild_not_found`. */
class GuildNotFound : RuntimeException("guild_not_found")

/** Vlasnik napušta zajednicu (§7.2 „Napuštanje”) → 409 `owner_cannot_leave`. */
class OwnerCannotLeave : RuntimeException("owner_cannot_leave")

/** Poziv ne postoji, istekao je ili je opozvan, i za već aktivnog člana (§7.2, §9.3) → 410 `invite_invalid`. */
class InviteInvalid : RuntimeException("invite_invalid")

/** Kanal nije pronađen ili je u međuvremenu obrisan. */
class ChannelNotFound : RuntimeException("channel_not_found")

/** Tražena pozicija je van rasporeda kanala u ovoj zajednici. */
class InvalidChannelPosition : RuntimeException("invalid_request")
