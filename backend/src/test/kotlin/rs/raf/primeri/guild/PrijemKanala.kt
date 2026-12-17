package rs.raf.primeri.guild

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.modulith.events.ApplicationModuleListener
import org.springframework.stereotype.Component
import rs.raf.dsrm.guild.ChannelCreated
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Učitava se samo u testovima objave. Prijem beležimo i kad se posao slušaoca poništi. */
@Component
class PrijemKanala(private val jdbc: JdbcTemplate) {
  val primljeno = CopyOnWriteArrayList<ChannelCreated>()

  @Volatile
  var zadrzi: CountDownLatch? = null

  @ApplicationModuleListener
  fun obradi(dogadjaj: ChannelCreated) {
    primljeno.add(dogadjaj)
    zadrzi?.let { check(it.await(30, TimeUnit.SECONDS)) }
    jdbc.update("insert into public.t08_obrada values (?) on conflict do nothing", dogadjaj.channelId)
  }
}
