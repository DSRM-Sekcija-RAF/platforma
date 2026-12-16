package rs.raf.dsrm.auth

import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.Statement
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource

/**
 * Testni omotač oko [DataSource]. Broji izvršene SQL upite po tabeli i pamti njihov tekst,
 * da testovi mogu deterministički da dokažu redosled koraka, bez merenja vremena:
 *  - `token_invalid` se vraća PRE upita sesije (T2: pokvaren token daje nula upita na `auth.session`),
 *  - `429` se vraća PRE čitanja naloga (O2: blokirana prijava daje nula upita na `auth.account`),
 *  - verifikacija sesije radi jedan PK upit NA SVAKOM pozivu (T1: 1+1; keš bi ovde dao 1+0).
 *
 * Umotava pravi izvor podataka (`DataSource by cilj`) i presreće `createStatement`/
 * `prepareStatement`/`prepareCall` i njihove `execute*` metode. Naziv tabele se izvlači iz
 * obrasca `FROM|INTO|UPDATE <šema.tabela>`. SQL prosleđen u `prepareStatement` broji se tek
 * kada se upit stvarno izvrši. Samo za testove — nikad u produkciji.
 */
class BrojacUpita(private val cilj: DataSource) : DataSource by cilj {

  private val upiti = ConcurrentHashMap<String, AtomicInteger>()
  private val tekstovi: MutableMap<String, MutableList<String>> = ConcurrentHashMap()

  /** Broj execute-upita koji spominju tabelu (npr. `auth.session`) od poslednjeg [reset]. */
  fun broj(tabela: String): Int = upiti[tabela.lowercase()]?.get() ?: 0

  /** SQL tekstovi tih upita, redosledom izvršavanja. */
  fun sqlovi(tabela: String): List<String> = tekstovi[tabela.lowercase()].orEmpty()

  fun reset() {
    upiti.clear()
    tekstovi.clear()
  }

  override fun getConnection(): Connection = obrniVeza(cilj.connection)

  override fun getConnection(username: String?, password: String?): Connection =
    obrniVeza(cilj.getConnection(username, password))

  private fun obrniVeza(veza: Connection): Connection =
    Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Connection::class.java)) { _, metoda, args ->
      val rezultat = metoda.invoke(veza, *args.orEmpty())
      when {
        metoda.name == "createStatement" && rezultat is Statement -> obrniStatement(rezultat, null)
        metoda.name in PRIPREMA && rezultat is Statement && args?.firstOrNull() is String ->
          obrniStatement(rezultat, args[0] as String)
        else -> rezultat
      }
    } as Connection

  private fun obrniStatement(statement: Statement, pripremljeniSql: String?): Statement =
    // proksi mora da nosi SVE sučelja stvarnog statementa (PreparedStatement/CallableStatement) —
    // pozivalac (JdbcTemplate, Flyway) kaže rezultat na te tipove; samo Statement → ClassCastException
    Proxy.newProxyInstance(
      javaClass.classLoader,
      statement.javaClass.interfaces.takeIf { it.isNotEmpty() } ?: arrayOf(Statement::class.java),
    ) { _, metoda, args ->
      if (metoda.name.startsWith("execute")) {
        zapisi((args?.firstOrNull() as? String) ?: pripremljeniSql)
      }
      metoda.invoke(statement, *args.orEmpty())
    } as Statement

  private fun zapisi(sql: String?) {
    sql ?: return
    REGEX.findAll(sql).forEach {
      val tabela = it.groupValues[1].lowercase()
      upiti.computeIfAbsent(tabela) { AtomicInteger() }.incrementAndGet()
      tekstovi.computeIfAbsent(tabela) { Collections.synchronizedList(mutableListOf()) }.add(sql)
    }
  }

  companion object {
    private val PRIPREMA = setOf("prepareStatement", "prepareCall")
    private val REGEX = Regex("""(?i)\b(?:from|into|update)\s+([a-z_][a-z0-9_]*\.[a-z_][a-z0-9_]*)(?=[\s(,;)]|$)""")
  }
}
