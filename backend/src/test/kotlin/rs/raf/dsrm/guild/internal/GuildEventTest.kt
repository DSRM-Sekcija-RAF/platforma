package rs.raf.dsrm.guild.internal

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.support.TransactionTemplate
import rs.raf.dsrm.RegistarDogadjaja
import rs.raf.dsrm.TestcontainersConfiguration
import rs.raf.dsrm.guild.ChannelCreated
import rs.raf.dsrm.guild.Guild
import rs.raf.primeri.guild.PrijemKanala
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith

@SpringBootTest(properties = ["spring.task.execution.pool.core-size=1", "spring.task.execution.pool.max-size=1"])
@Import(TestcontainersConfiguration::class, PrijemKanala::class)
@RecordApplicationEvents
class GuildEventTest @Autowired constructor(
  private val guild: Guild,
  private val jdbc: JdbcTemplate,
  private val tx: TransactionTemplate,
  private val prijem: PrijemKanala,
  private val izvrsilac: ThreadPoolTaskExecutor,
) {
  @BeforeEach
  fun pripremi() {
    jdbc.execute("create table if not exists public.t08_obrada (channel_id uuid primary key)")
  }

  @AfterEach
  fun zavrsi() {
    prijem.zadrzi?.countDown()
    prijem.zadrzi = null
    // Jedna nit, pa ovaj zadatak dolazi na red tek po završetku zakazanih slušalaca (T04).
    sacekajObradu()
  }

  @Test
  fun s5PonistavanjeObuhvataSvihSedamRedovaIObjavu() {
    val owner = UUID.randomUUID()
    val stara = tx.execute { guild.create(owner, "Postojeća") }
    sacekajObradu()
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(obradjeno()).contains(stara.channelId)

    val tabele = listOf("guild", "member", "role", "member_role", "channel")
    fun stanje() = tabele.associateWith { tabela -> jdbc.queryForList("select * from guild.$tabela").toSet() }
    val pre = stanje()
    val prijemi = prijem.primljeno.toList()
    val poslovi = obradjeno().toSet()

    prijem.zadrzi = CountDownLatch(1)
    val nova = tx.execute { status ->
      val rezultat = guild.create(owner, "Poništena")
      val posleUpisa = stanje()
      val dodato = tabele.map { tabela ->
        val kljuc = if (tabela == "guild") "id" else "guild_id"
        posleUpisa.getValue(tabela).count { it[kljuc] == rezultat.guildId }
      }
      assertThat(dodato).containsExactly(1, 1, 3, 1, 1)
      assertThat(objave(rezultat.channelId)).hasSize(1)
      status.setRollbackOnly()
      rezultat
    }

    prijem.zadrzi!!.countDown()
    sacekajObradu()
    assertThat(stanje()).isEqualTo(pre)
    assertThat(objave(nova.channelId)).isEmpty()
    assertThat(prijem.primljeno).containsExactlyElementsOf(prijemi)
    assertThat(obradjeno().toSet()).isEqualTo(poslovi)
  }

  @Test
  fun s4KreiranjeObjavljujeSamoDogadjajPocetnogKanala(@Autowired dogadjaji: ApplicationEvents) {
    val nova = tx.execute {
      dogadjaji.clear()
      val kreirana = guild.create(UUID.randomUUID(), "Sekcija")
      // Registar prati samo događaje sa trajnim slušaocem. Ovde se broje sve objave tokom create.
      assertThat(dogadjaji.stream(Any::class.java).toList())
        .containsExactly(ChannelCreated(kreirana.guildId, kreirana.channelId, "opšte", 0))
      kreirana
    }
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(obradjeno()).contains(nova.channelId)
  }

  private fun sacekajObradu() {
    izvrsilac.submit {}.get(15, TimeUnit.SECONDS)
  }

  private fun objave(channel: UUID, db: JdbcTemplate = jdbc) =
    RegistarDogadjaja.redovi(db).filter {
      it.slusalac.contains(PrijemKanala::class.java.name) &&
        it.tipDogadjaja == ChannelCreated::class.java.name && it.dogadjaj.contains(channel.toString())
    }

  private fun obradjeno() = jdbc.queryForList("select channel_id from public.t08_obrada", UUID::class.java)

  @Test
  fun s4ObjavaPostajeVidljivaPoslePotvrde() {
    val owner = UUID.randomUUID()
    assertFailsWith<IllegalTransactionStateException> { guild.create(owner, "Bez transakcije") }
    val signal = CountDownLatch(1)
    prijem.zadrzi = signal
    val created = tx.execute {
      val nova = guild.create(owner, "Sekcija")
      assertThat(objave(nova.channelId)).hasSize(1)
      jdbc.dataSource!!.connection.use { veza ->
        val druga = JdbcTemplate(SingleConnectionDataSource(veza, true))
        assertThat(objave(nova.channelId, druga)).isEmpty()
      }
      assertThat(prijem.primljeno.none { it.channelId == nova.channelId }).isTrue()
      nova
    }
    val id = created.channelId
    val kanal = jdbc.queryForMap("select * from guild.channel where id = ?", id)
    val ocekivano = ChannelCreated(created.guildId, id, kanal["name"] as String, kanal["position"] as Int)
    await().atMost(Duration.ofSeconds(15)).untilAsserted {
      assertThat(prijem.primljeno).contains(ocekivano)
    }
    assertThat(objave(id)).hasSize(1)
    assertThat(obradjeno()).doesNotContain(id)
    signal.countDown()
    RegistarDogadjaja.sacekajDaNestanu(jdbc)
    assertThat(prijem.primljeno.filter { it.channelId == id }).containsExactly(ocekivano)
    assertThat(obradjeno()).contains(id)
  }
}
