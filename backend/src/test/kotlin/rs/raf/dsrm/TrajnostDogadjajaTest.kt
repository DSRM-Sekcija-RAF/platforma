package rs.raf.dsrm

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.awaitility.Awaitility.await
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import rs.raf.primeri.trajnost.KontrolaSlusalaca
import rs.raf.primeri.trajnost.PrimerTrajnihDogadjaja
import rs.raf.primeri.trajnost.ProbniServis
import java.sql.DriverManager
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * T04 (issue #18): trajni događaji kroz registar Spring Modulith-a (MVP_arhitektura §5.2–§5.6).
 * Svaki test ima sopstveni kontejner, da ista baza preživi gašenje i ponovni start aplikacije.
 */
class TrajnostDogadjajaTest {

  @Test
  fun `S1 tabelu dogadjaja pravi Flyway migracija u semi platform, ne biblioteka`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Bez migracija tabela ne postoji, pa registar pada već pri startu: biblioteka je ne pravi sama (§5.4).
      assertThatThrownBy {
        RegistarDogadjaja.pokreni(postgres, argumenti = listOf("--spring.flyway.enabled=false")).close()
      }
        .describedAs("start bez migracija")
        .hasStackTraceContaining("relation \"platform.event_publication\" does not exist")

      RegistarDogadjaja.pokreni(postgres).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)

        val kolone = jdbc.queryForList(
          """
          select column_name || ' ' || data_type from information_schema.columns
          where table_schema = 'platform' and table_name = 'event_publication'
          order by ordinal_position
          """,
          String::class.java,
        )
        assertThat(kolone)
          .describedAs("kolone tabele iz §5.4")
          .containsExactly(
            "id uuid",
            "listener_id text",
            "event_type text",
            "serialized_event text",
            "publication_date timestamp with time zone",
            "completion_date timestamp with time zone",
            "status text",
            "completion_attempts integer",
            "last_resubmission_date timestamp with time zone",
          )

        val primarniKljuc = jdbc.queryForList(
          """
          select a.attname from pg_index i
          join pg_attribute a on a.attrelid = i.indrelid and a.attnum = any(i.indkey)
          where i.indrelid = 'platform.event_publication'::regclass and i.indisprimary
          """,
          String::class.java,
        )
        assertThat(primarniKljuc).describedAs("primarni ključ").containsExactly("id")

        val migracije = jdbc.queryForList(
          "select script from flyway_schema_history where success and script like 'platform/%'",
          String::class.java,
        )
        // Kasnije migracije u platform su dozvoljene; tabelu događaja pravi ova.
        assertThat(migracije)
          .describedAs("Flyway migracija šeme platform")
          .contains("platform/V9__platform_event_publication.sql")
      }
    }
  }

  @Test
  fun `S2 posle commit-a oba slusaoca jednom obrade dogadjaj, a redovi registra nestanu`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)

        var redoviUTransakciji = emptyList<RegistarDogadjaja.Red>()
        var redovaIzDrugeVeze = -1
        aplikacija.getBean(ProbniServis::class.java).zapisi("s2") {
          redoviUTransakciji = RegistarDogadjaja.redovi(jdbc)
          redovaIzDrugeVeze = brojRedovaRegistraIzDrugeVeze(postgres)
        }

        assertThat(redoviUTransakciji.map { it.slusalac })
          .describedAs("redovi registra u toku transakcije, po jedan za slušaoca")
          .hasSize(2)
          .anyMatch { it.contains("PrviSlusalac") }
          .anyMatch { it.contains("DrugiSlusalac") }
        assertThat(redoviUTransakciji.map { it.pokusaji })
          .describedAs("broj pokušaja pri upisu (§5.2)")
          .containsExactly(1, 1)
        assertThat(redovaIzDrugeVeze)
          .describedAs("redovi registra pre commit-a, gledano iz druge veze")
          .isZero()

        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(aplikacija.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi događaja")
          .containsExactlyInAnyOrder("prvi:s2", "drugi:s2")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s2", "drugi:s2")
        assertThat(PrimerTrajnihDogadjaja.podaci(jdbc)).describedAs("podatak servisa").containsExactly("s2")
        // Običan slušalac je primio događaj, a red u registru nije dobio (provereno brojem redova gore).
        assertThat(aplikacija.getBean(KontrolaSlusalaca::class.java).obicni)
          .describedAs("običan slušalac posle commit-a")
          .containsExactly("s2")
      }
    }
  }

  @Test
  fun `S3 posle rollback-a nema podatka ni reda registra, a slusaoci nisu pozvani`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        val servis = aplikacija.getBean(ProbniServis::class.java)

        assertThatThrownBy { servis.zapisi("s3") { throw IllegalStateException("probni rollback") } }
          .describedAs("izuzetak u transakciji servisa")
          .hasMessage("probni rollback")
        assertThat(PrimerTrajnihDogadjaja.podaci(jdbc)).describedAs("podatak posle rollback-a").isEmpty()
        assertThat(RegistarDogadjaja.redovi(jdbc)).describedAs("redovi registra posle rollback-a").isEmpty()

        // Slušaoci rade posle commit-a. Sledeći, uspešan događaj obrade oba slušaoca; ako bi događaj iz
        // poništene transakcije ikad stigao do slušaoca, video bi se među prijemima.
        servis.zapisi("s3-posle")
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(aplikacija.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi događaja")
          .containsExactlyInAnyOrder("prvi:s3-posle", "drugi:s3-posle")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s3-posle", "drugi:s3-posle")
      }
    }
  }

  @Test
  fun `S4 kad jedan slusalac padne, podatak ostaje, njegov red je FAILED, a red drugog nestaje`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        val kontrola = aplikacija.getBean(KontrolaSlusalaca::class.java)
        kontrola.obara = setOf("drugi")

        aplikacija.getBean(ProbniServis::class.java).zapisi("s4")

        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra posle obrade")
            .containsExactly("DrugiSlusalac FAILED")
        }
        assertThat(PrimerTrajnihDogadjaja.podaci(jdbc)).describedAs("podatak servisa").containsExactly("s4")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc)).describedAs("posao slušalaca").containsExactly("prvi:s4")

        // Neuspeli slušalac se ne poziva ponovo dok aplikacija radi; ponovo se šalje tek pri startu (S5).
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(3)).untilAsserted {
          assertThat(kontrola.prijemi).describedAs("prijemi događaja").containsExactlyInAnyOrder("prvi:s4", "drugi:s4")
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra dok aplikacija radi")
            .containsExactly("DrugiSlusalac FAILED")
        }
      }
    }
  }

  @Test
  fun `S5 posle restarta neuspeli slusalac dobija dogadjaj ponovo, a uspesni se ne poziva`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        prva.getBean(KontrolaSlusalaca::class.java).obara = setOf("drugi")
        prva.getBean(ProbniServis::class.java).zapisi("s5")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra pre restarta")
            .containsExactly("DrugiSlusalac FAILED")
        }
      }

      // Nova aplikacija nad istom bazom; njeni slušaoci rade ispravno.
      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { druga ->
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(druga.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi posle restarta")
          .containsExactly("drugi:s5")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s5", "drugi:s5")
      }
    }
  }

  @Test
  fun `S6 dogadjaj potvrdjen pre zastoja aplikacije stize posle restarta`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Prva aplikacija „stane” posle commit-a: slušaoci čekaju signal koji ne stiže, pa posao ne rade.
      // Proces se ne prekida stvarno; red u bazi ostavlja sama biblioteka, kao pri padu.
      val signal = CountDownLatch(1)
      val prva = RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java)
      try {
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        prva.getBean(KontrolaSlusalaca::class.java).zadrzava = signal
        prva.getBean(ProbniServis::class.java).zapisi("s6")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra dok prva aplikacija stoji")
            .containsExactlyInAnyOrder("PrviSlusalac PROCESSING", "DrugiSlusalac PROCESSING")
        }
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc)).describedAs("posao pre restarta").isEmpty()

        RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { druga ->
          val jdbcDruge = druga.getBean(JdbcTemplate::class.java)
          RegistarDogadjaja.sacekajDaNestanu(jdbcDruge)
          assertThat(druga.getBean(KontrolaSlusalaca::class.java).prijemi)
            .describedAs("prijemi posle restarta")
            .containsExactlyInAnyOrder("prvi:s6", "drugi:s6")
          assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbcDruge))
            .describedAs("posao slušalaca")
            .containsExactlyInAnyOrder("prvi:s6", "drugi:s6")
        }
      } finally {
        // Gašenje čeka slušaoce koji rade (do 30 s), pa ih prvo pustimo. Posao im je idempotentan.
        signal.countDown()
        prva.close()
      }
    }
  }

  @Test
  fun `S7 kad aplikacija stane posle posla, a pre oznake zavrsetka, dogadjaj stize ponovo, a posao ostaje jedan`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Baza privremeno odbija brisanje reda registra: posao slušalaca prođe, a oznaka završetka ne.
      // Proces se ne prekida stvarno; red u bazi ostavlja sama biblioteka, kao pri padu u tom trenutku.
      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        kaoVlasnik(postgres, *ODBIJ_BRISANJE_REDA)
        prva.getBean(ProbniServis::class.java).zapisi("s7")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
            .describedAs("posao slušalaca pre restarta")
            .containsExactlyInAnyOrder("prvi:s7", "drugi:s7")
        }
      }
      kaoVlasnik(postgres, "drop trigger t04_odbij_brisanje on platform.event_publication")
      assertThat(brojRedovaRegistraIzDrugeVeze(postgres)).describedAs("redovi registra pre restarta").isEqualTo(2)

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { druga ->
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(druga.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("isti događaj stiže drugi put")
          .containsExactlyInAnyOrder("prvi:s7", "drugi:s7")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca posle dve isporuke")
          .containsExactlyInAnyOrder("prvi:s7", "drugi:s7")
      }
    }
  }

  @Test
  fun `S8 kad aplikacija stane usred ponovnog slanja, sledeci start isporuci sve dogadjaje`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Dva događaja, oba slušaoca padnu: četiri reda čekaju sledeći start, svaki sa jednim pokušajem.
      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        prva.getBean(KontrolaSlusalaca::class.java).obara = setOf("prvi", "drugi")
        prva.getBean(ProbniServis::class.java).zapisi("s8a")
        prva.getBean(ProbniServis::class.java).zapisi("s8b")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::statusIPokusaji))
            .describedAs("redovi registra posle prve aplikacije")
            .containsExactly("FAILED 1", "FAILED 1", "FAILED 1", "FAILED 1")
        }
      }

      // Druga aplikacija „stane” usred ponovnog slanja: jedan red je u obradi, a tri čekaju kao RESUBMITTED.
      // Proces se ne prekida stvarno.
      val druga = pokreniZadrzanu(postgres)
      try {
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::statusIPokusaji))
            .describedAs("redovi registra dok druga aplikacija stoji")
            .containsExactlyInAnyOrder("PROCESSING 2", "RESUBMITTED 2", "RESUBMITTED 2", "RESUBMITTED 2")
        }

        // Treća aplikacija ponovo šalje sva četiri reda, i one koji su ostali RESUBMITTED (§5.3, §5.5);
        // zadržana je od starta da se vidi broj pokušaja pre obrade (§5.2).
        val treca = pokreniZadrzanu(postgres)
        try {
          val jdbcTrece = treca.getBean(JdbcTemplate::class.java)
          await().atMost(Duration.ofSeconds(15)).untilAsserted {
            assertThat(RegistarDogadjaja.redovi(jdbcTrece).map(::statusIPokusaji))
              .describedAs("redovi registra na početku trećeg starta")
              .containsExactlyInAnyOrder("PROCESSING 3", "RESUBMITTED 3", "RESUBMITTED 3", "RESUBMITTED 3")
          }
          treca.getBean(KontrolaSlusalaca::class.java).zadrzava?.countDown()

          RegistarDogadjaja.sacekajDaNestanu(jdbcTrece)
          assertThat(treca.getBean(KontrolaSlusalaca::class.java).prijemi)
            .describedAs("prijemi posle još jednog starta")
            .containsExactlyInAnyOrder("prvi:s8a", "drugi:s8a", "prvi:s8b", "drugi:s8b")
          assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbcTrece))
            .describedAs("posao slušalaca")
            .containsExactlyInAnyOrder("prvi:s8a", "drugi:s8a", "prvi:s8b", "drugi:s8b")
        } finally {
          zatvoriZadrzanu(treca)
        }
      } finally {
        zatvoriZadrzanu(druga)
      }
    }
  }

  @Test
  fun `S9 korisnik baze jednog modula objavi i primi dogadjaj, a ostalo u platform i tudja sema su odbijeni`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Migracije, probne tabele i još jednu tabelu u platform pravi vlasnik baze; korisnik modula
      // dobija prava na tabele koje tada postoje (§10.1).
      RegistarDogadjaja.pokreni(postgres).use { PrimerTrajnihDogadjaja.napraviTabele(it.getBean(JdbcTemplate::class.java)) }
      kaoVlasnik(postgres, "create table platform.t04_druga (x int)")
      val modul = TestcontainersConfiguration.korisnikSamoZaSemu(postgres, "auth")
      // Probne tabele primera su u public, a ne u šemi modula, pa im prava dajemo posebno.
      kaoVlasnik(postgres, "grant select, insert, update, delete on public.t04_podatak, public.t04_obrada to ${modul.korisnik}")

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java, kao = modul).use { aplikacija ->
        val jdbc = aplikacija.getBean(JdbcTemplate::class.java)
        assertThat(jdbc.queryForObject("select current_user", String::class.java)).isEqualTo("modul_auth")

        aplikacija.getBean(ProbniServis::class.java).zapisi("s9")
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(aplikacija.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi događaja")
          .containsExactlyInAnyOrder("prvi:s9", "drugi:s9")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s9", "drugi:s9")

        assertThatThrownBy { jdbc.queryForList("select * from platform.t04_druga") }
          .describedAs("druga tabela u šemi platform")
          .hasStackTraceContaining("permission denied for table t04_druga")
        // Ni upis ni drugo pravo na tabeli (PostgreSQL 18): prava korisnika modula u platform su samo na
        // tabelu događaja (§10.1).
        assertThat(
          jdbc.queryForList(
            """
            select p from unnest(array[
              'SELECT', 'INSERT', 'UPDATE', 'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER', 'MAINTAIN'
            ]) p
            where has_table_privilege('platform.t04_druga', p)
            """,
            String::class.java,
          ),
        )
          .describedAs("prava na drugu tabelu u šemi platform")
          .isEmpty()
        assertThatThrownBy { jdbc.queryForList("select * from users.profile") }
          .describedAs("tuđa šema")
          .hasStackTraceContaining("permission denied for schema users")
      }
    }
  }

  @Test
  fun `S10 objava van transakcije upise red, a slusaoci dobijaju dogadjaj tek posle restarta`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        val kontrola = prva.getBean(KontrolaSlusalaca::class.java)

        prva.getBean(ProbniServis::class.java).zapisiBezTransakcije("s10")

        // Greške nema: redovi su upisani, ali se slušaoci ne pozivaju dok aplikacija radi (§5.6, pravilo 1).
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(3)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra posle objave van transakcije")
            .containsExactlyInAnyOrder("PrviSlusalac PUBLISHED", "DrugiSlusalac PUBLISHED")
          assertThat(kontrola.prijemi).describedAs("prijemi dok aplikacija radi").isEmpty()
        }
        assertThat(PrimerTrajnihDogadjaja.podaci(jdbc)).describedAs("podatak servisa").containsExactly("s10")
      }

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { druga ->
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(druga.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi posle restarta")
          .containsExactlyInAnyOrder("prvi:s10", "drugi:s10")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s10", "drugi:s10")
      }
    }
  }

  @ParameterizedTest(name = "slušalac {0}")
  @ValueSource(strings = ["prvi", "drugi"])
  fun `S11 kad slusalac padne posle svog upisa, upis se ponisti, a posle restarta posao postoji jednom`(slusalac: String) {
    val ostali = if (slusalac == "prvi") "drugi" else "prvi"
    val klasa = slusalac.replaceFirstChar { it.uppercase() } + "Slusalac"
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Slušalac upiše svoj posao, pa padne: njegova transakcija se poništi (§5.2), a red ostaje FAILED.
      // Proverava se za oba slušaoca, jer svaki ima svoju anotaciju.
      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        prva.getBean(KontrolaSlusalaca::class.java).obaraPosleUpisa = setOf(slusalac)
        prva.getBean(ProbniServis::class.java).zapisi("s11")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::slusalacIStatus))
            .describedAs("redovi registra posle obrade")
            .containsExactly("$klasa FAILED")
        }
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca pre restarta")
          .containsExactly("$ostali:s11")
        assertThat(PrimerTrajnihDogadjaja.podaci(jdbc)).describedAs("podatak servisa").containsExactly("s11")
      }

      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { druga ->
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        RegistarDogadjaja.sacekajDaNestanu(jdbc)
        assertThat(druga.getBean(KontrolaSlusalaca::class.java).prijemi)
          .describedAs("prijemi posle restarta")
          .containsExactly("$slusalac:s11")
        assertThat(PrimerTrajnihDogadjaja.obradjeno(jdbc))
          .describedAs("posao slušalaca")
          .containsExactlyInAnyOrder("prvi:s11", "drugi:s11")
      }
    }
  }

  @Test
  fun `S12 skripta posle migracija vraca zaostale RESUBMITTED redove u FAILED, a ostale ne dira`() {
    PostgreSQLContainer(DockerImageName.parse(TestcontainersConfiguration.POSTGRES_IMAGE)).use { postgres ->
      postgres.start()

      // Kao u S8: četiri reda FAILED, pa druga aplikacija stane sa jednim redom u obradi i tri RESUBMITTED.
      RegistarDogadjaja.pokreni(postgres, PrimerTrajnihDogadjaja::class.java).use { prva ->
        val jdbc = prva.getBean(JdbcTemplate::class.java)
        PrimerTrajnihDogadjaja.napraviTabele(jdbc)
        prva.getBean(KontrolaSlusalaca::class.java).obara = setOf("prvi", "drugi")
        prva.getBean(ProbniServis::class.java).zapisi("s12a")
        prva.getBean(ProbniServis::class.java).zapisi("s12b")
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::statusIPokusaji))
            .describedAs("redovi registra posle prve aplikacije")
            .containsExactly("FAILED 1", "FAILED 1", "FAILED 1", "FAILED 1")
        }
      }

      val druga = pokreniZadrzanu(postgres)
      try {
        val jdbc = druga.getBean(JdbcTemplate::class.java)
        await().atMost(Duration.ofSeconds(15)).untilAsserted {
          assertThat(RegistarDogadjaja.redovi(jdbc).map(::statusIPokusaji))
            .describedAs("redovi registra dok druga aplikacija stoji")
            .containsExactlyInAnyOrder("PROCESSING 2", "RESUBMITTED 2", "RESUBMITTED 2", "RESUBMITTED 2")
        }

        // Samo Flyway, bez registra: korak koji se pri startu izvrši pre ponovnog slanja (§5.5). Novih
        // migracija nema, a skripta posle migracija se izvršava i tada.
        Flyway.configure().dataSource(postgres.jdbcUrl, postgres.username, postgres.password).load().migrate()

        assertThat(RegistarDogadjaja.redovi(jdbc).map(::statusIPokusaji))
          .describedAs("redovi registra posle skripte, pre ponovnog slanja")
          .containsExactlyInAnyOrder("PROCESSING 2", "FAILED 2", "FAILED 2", "FAILED 2")
      } finally {
        zatvoriZadrzanu(druga)
      }
    }
  }

  private fun kaoVlasnik(postgres: PostgreSQLContainer, vararg naredbe: String) {
    DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { veza ->
      veza.createStatement().use { naredba -> naredbe.forEach(naredba::execute) }
    }
  }

  // Npr. „DrugiSlusalac FAILED” za slušaoca rs.raf.primeri.trajnost.DrugiSlusalac.naProbu(…).
  private fun slusalacIStatus(red: RegistarDogadjaja.Red): String =
    red.slusalac.substringBefore("(").substringBeforeLast(".").substringAfterLast(".") + " " + red.status

  // Npr. „RESUBMITTED 2”: status i broj pokušaja.
  private fun statusIPokusaji(red: RegistarDogadjaja.Red): String = "${red.status} ${red.pokusaji}"

  /**
   * Aplikacija koja „stane” na početku ponovnog slanja: ima jednu nit za slušaoce, a slušaoci od starta
   * čekaju signal (`KontrolaSlusalaca.zadrzava`). Jedan red je tada u obradi, ostali čekaju kao RESUBMITTED.
   */
  private fun pokreniZadrzanu(postgres: PostgreSQLContainer) =
    RegistarDogadjaja.pokreni(
      postgres,
      PrimerTrajnihDogadjaja::class.java,
      argumenti = listOf("--spring.task.execution.pool.core-size=1", "--primer.trajnost.zadrzi-od-starta=true"),
    )

  private fun zatvoriZadrzanu(aplikacija: ConfigurableApplicationContext) {
    aplikacija.use {
      it.getBean(KontrolaSlusalaca::class.java).zadrzava?.countDown()
      // Jedina nit izvršava ovaj zadatak tek posle svih zakazanih slušalaca. Do tada im treba baza.
      val izvrsilac = it.getBean("applicationTaskExecutor", ThreadPoolTaskExecutor::class.java)
      izvrsilac.submit {}.get(15, TimeUnit.SECONDS)
    }
  }

  // Druga veza ne učestvuje u transakciji servisa, pa vidi samo potvrđene redove.
  private fun brojRedovaRegistraIzDrugeVeze(postgres: PostgreSQLContainer): Int =
    DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { veza ->
      veza.createStatement().use { naredba ->
        naredba.executeQuery("select count(*) from platform.event_publication").use { rezultat ->
          rezultat.next()
          rezultat.getInt(1)
        }
      }
    }

  private companion object {
    val ODBIJ_BRISANJE_REDA = arrayOf(
      """
      create function public.t04_odbij_brisanje() returns trigger language plpgsql as
      'begin raise exception ''probno: brisanje reda registra je odbijeno''; end'
      """,
      """
      create trigger t04_odbij_brisanje before delete on platform.event_publication
      for each row execute function public.t04_odbij_brisanje()
      """,
    )
  }
}
