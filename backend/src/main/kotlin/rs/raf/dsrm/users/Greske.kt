package rs.raf.dsrm.users

/**
 * Tipizirana greška Users modula (§9.2): `Invalid` nosi razlog formata; `api` sloj ga prevodi u
 * 400 `invalid_request` (§9.3). Pravila `display_name` su iz §7.1 (1–80 kodnih tačaka nakon NFC,
 * bez kontrolnih znakova i preloma reda, i na krajevima) — ista granica važi i za `PATCH /users/me`.
 */
class Invalid(val razlog: String) : RuntimeException(razlog)
