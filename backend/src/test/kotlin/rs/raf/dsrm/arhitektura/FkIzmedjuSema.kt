package rs.raf.dsrm.arhitektura

import org.springframework.jdbc.core.JdbcTemplate

/** Strani ključevi koji prelaze granicu šeme (MVP_arhitektura §6.9); dozvoljeni su samo unutar šeme. */
object FkIzmedjuSema {

  /** Ime je `šema.tabela.ograničenje`, isti oblik kao u `arch/allowlist.txt`. */
  data class Fk(val ime: String, val ciljnaSema: String)

  /** Upit iz §10.1, dopunjen imenom tabele (`from_table`) da izuzetak može tačno da imenuje ograničenje. */
  private const val UPIT = """
    SELECT con.conname, src.nspname AS from_schema, sc.relname AS from_table, dst.nspname AS to_schema
    FROM pg_constraint con
    JOIN pg_class      sc  ON sc.oid = con.conrelid
    JOIN pg_namespace  src ON src.oid = sc.relnamespace
    JOIN pg_class      dc  ON dc.oid = con.confrelid
    JOIN pg_namespace  dst ON dst.oid = dc.relnamespace
    WHERE con.contype = 'f' AND src.nspname <> dst.nspname
    ORDER BY 2, 3, 1
  """

  fun pronadji(jdbc: JdbcTemplate): List<Fk> =
    jdbc.query(UPIT) { red, _ ->
      Fk(
        ime = "${red.getString("from_schema")}.${red.getString("from_table")}.${red.getString("conname")}",
        ciljnaSema = red.getString("to_schema"),
      )
    }
}
