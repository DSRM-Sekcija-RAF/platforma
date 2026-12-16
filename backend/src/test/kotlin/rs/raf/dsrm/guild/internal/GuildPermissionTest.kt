package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.Permission
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class GuildPermissionTest @Autowired constructor(
  private val guild: Guild,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
) {
  private val user = UUID.randomUUID()

  private fun zajednica(uloga: String? = "Administrator", status: String = "active"): UUID = tx.execute {
    val id = guild.create(UUID.randomUUID(), "Sekcija").guildId
    if (uloga != null) {
      jdbc.update(
        "insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, ?, now())", id, user, status,
      )
      val dodato = jdbc.update(
        """insert into guild.member_role (guild_id, user_id, role_id)
           select guild_id, ?, id from guild.role where guild_id = ? and name = ?""",
        user, id, uloga,
      )
      check(dodato == 1)
    }
    id
  }

  private fun probniUpis(id: UUID): Boolean {
    if (!guild.resolveForWrite(user, id, Permission.CHANNEL_CREATE)) return false
    jdbc.update("insert into public.t08_upis (guild_id) values (?)", id)
    return true
  }

  private fun brojUpisa(id: UUID) =
    jdbc.queryForObject("select count(*) from public.t08_upis where guild_id = ?", Int::class.java, id)

  /** Druga veza mora čekati baš prvu. Potvrdu daje PostgreSQL dok je prva transakcija otvorena. */
  private fun <T : Any> podBravom(ponisti: Boolean, prva: () -> Unit, druga: () -> T): T {
    jdbc.execute("create table if not exists public.t08_upis (guild_id uuid not null)")
    return Executors.newSingleThreadExecutor().use { izvrsilac ->
      val ishod = tx.execute { status ->
        prva()
        val pid = CompletableFuture<Int>()
        val posao = izvrsilac.submit<T> {
          tx.execute {
            jdbc.execute("set local lock_timeout = '15s'")
            pid.complete(jdbc.queryForObject("select pg_backend_pid()", Int::class.java)!!)
            druga()
          }
        }
        val drugi = pid.get(10, TimeUnit.SECONDS)
        await().pollInSameThread().atMost(Duration.ofSeconds(10)).until {
          posao.isDone || jdbc.queryForObject(
            "select pg_backend_pid() = any(pg_blocking_pids(?))", Boolean::class.java, drugi,
          ) == true
        }
        assertThat(posao.isDone).describedAs("druga transakcija čeka prvu").isFalse()
        if (ponisti) status.setRollbackOnly()
        posao
      }
      ishod.get(10, TimeUnit.SECONDS)
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun s8UpisPrePromene(ponisti: Boolean) {
    val id = zajednica()
    podBravom(
      ponisti,
      prva = { assertThat(probniUpis(id)).isTrue() },
      druga = { promeniUClana(id) },
    )
    assertThat(tx.execute { probniUpis(id) }).isFalse()
    assertThat(brojUpisa(id)).isEqualTo(if (ponisti) 0 else 1)
  }

  @Test
  fun s8ProveraZaUpisNeZakljucavaDrugaClanstva() {
    val a = zajednica()
    val b = zajednica()
    val vlasnik = jdbc.queryForObject("select owner_id from guild.guild where id = ?", UUID::class.java, a)
    tx.executeWithoutResult {
      assertThat(guild.resolveForWrite(user, a, Permission.CHANNEL_CREATE)).isTrue()
      jdbc.dataSource!!.connection.use { veza ->
        val druga = JdbcTemplate(SingleConnectionDataSource(veza, true))
        val zakljucaj = "select * from guild.member where guild_id = ? and user_id = ? for update nowait"
        // Isti korisnik u B i drugi korisnik u A moraju biti slobodni za nezavisnu izmenu.
        druga.queryForMap(zakljucaj, b, user)
        druga.queryForMap(zakljucaj, a, vlasnik)
      }
    }
  }

  @Test
  fun s8DveProvereZaUpisMoguIstovremeno() {
    val id = zajednica()
    Executors.newSingleThreadExecutor().use { izvrsilac ->
      tx.executeWithoutResult {
        assertThat(guild.resolveForWrite(user, id, Permission.CHANNEL_CREATE)).isTrue()
        val druga = izvrsilac.submit<Boolean> {
          tx.execute {
            jdbc.execute("set local lock_timeout = '3s'")
            guild.resolveForWrite(user, id, Permission.CHANNEL_CREATE)
          }
        }
        assertThat(druga.get(10, TimeUnit.SECONDS)).isTrue()
      }
    }
  }

  @ParameterizedTest
  @CsvSource("uloga,false", "status,false", "uloga,true", "status,true")
  fun s7PromenaPreProvere(promena: String, ponisti: Boolean) {
    val id = zajednica()
    assertThat(guild.resolve(user, id, Permission.CHANNEL_CREATE)).isTrue()
    val dozvoljeno = podBravom(
      ponisti,
      prva = {
        if (promena == "uloga") {
          promeniUClana(id)
        } else {
          val n = jdbc.update("update guild.member set status = 'left' where guild_id = ? and user_id = ?", id, user)
          check(n == 1)
        }
      },
      druga = { probniUpis(id) },
    )
    assertThat(dozvoljeno).isEqualTo(ponisti)
    assertThat(brojUpisa(id)).isEqualTo(if (ponisti) 1 else 0)
  }

  private fun promeniUClana(id: UUID) {
    jdbc.queryForMap("select * from guild.member where guild_id = ? and user_id = ? for update", id, user)
    val promenjeno = jdbc.update(
      """update guild.member_role set role_id = (select id from guild.role where guild_id = ? and is_default)
         where guild_id = ? and user_id = ?""",
      id, id, user,
    )
    check(promenjeno == 1)
  }

  @Test
  fun s6PravaZaviseOdZajedniceClanstvaITrenutneUloge() {
    val a = zajednica()
    val b = zajednica("Član")
    val c = zajednica(status = "left")
    val d = zajednica(null)

    fun proveri(id: UUID, dozvole: Set<Permission>) {
      for (p in Permission.entries) {
        assertThat(guild.resolve(user, id, p)).describedAs("čitanje %s %s", id, p).isEqualTo(p in dozvole)
        assertThat(tx.execute { guild.resolveForWrite(user, id, p) })
          .describedAs("upis %s %s", id, p).isEqualTo(p in dozvole)
      }
    }
    val clanske = setOf(Permission.READ, Permission.WRITE, Permission.FILES_READ, Permission.FILES_WRITE)
    proveri(a, Permission.entries.toSet())
    proveri(b, clanske)
    proveri(c, emptySet())
    proveri(d, emptySet())
    tx.executeWithoutResult { promeniUClana(a) }
    proveri(a, clanske)
  }

  @Test
  fun s6ObicnoCitanjeNeZakljucavaAUpisZahtevaTransakciju() {
    val id = zajednica()
    assertFailsWith<IllegalTransactionStateException> { guild.resolveForWrite(user, id, Permission.READ) }
    tx.executeWithoutResult {
      assertThat(guild.resolve(user, id, Permission.READ)).isTrue()
      jdbc.dataSource!!.connection.use { veza ->
        JdbcTemplate(SingleConnectionDataSource(veza, true)).queryForMap(
          "select * from guild.member where guild_id = ? and user_id = ? for update nowait", id, user,
        )
      }
    }
  }
}
