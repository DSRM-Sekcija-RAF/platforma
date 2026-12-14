package rs.raf.primeri.aplikacija

import org.springframework.boot.autoconfigure.SpringBootApplication
import rs.raf.primeri.aplikacija.guild.ClanstvoAplikacija

/** Funkcija u fajlu klase aplikacije (`AplikacijaSaFunkcijomKt`) bi prenela poziv koji tabela §4.3 zabranjuje (users → guild). */
@SpringBootApplication
class AplikacijaSaFunkcijom

fun main() = println(AplikacijaSaFunkcijom::class.simpleName)

fun clanstvoZaProfil() = ClanstvoAplikacija().ime()
