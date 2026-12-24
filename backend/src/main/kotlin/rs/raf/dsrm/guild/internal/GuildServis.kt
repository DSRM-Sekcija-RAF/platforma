package rs.raf.dsrm.guild.internal

import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import rs.raf.dsrm.guild.ChannelCreated
import rs.raf.dsrm.guild.ChannelDeleted
import rs.raf.dsrm.guild.ChannelInfo
import rs.raf.dsrm.guild.ChannelNotFound
import rs.raf.dsrm.guild.ChannelPage
import rs.raf.dsrm.guild.ChannelResult
import rs.raf.dsrm.guild.ChannelSummary
import rs.raf.dsrm.guild.ChannelUpdated
import rs.raf.dsrm.guild.CreatedGuild
import rs.raf.dsrm.guild.Forbidden
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.GuildDeleted
import rs.raf.dsrm.guild.GuildNotFound
import rs.raf.dsrm.guild.GuildPage
import rs.raf.dsrm.guild.GuildSummary
import rs.raf.dsrm.guild.InvalidChannelPosition
import rs.raf.dsrm.guild.Invite
import rs.raf.dsrm.guild.InviteInvalid
import rs.raf.dsrm.guild.JoinResult
import rs.raf.dsrm.guild.MemberJoined
import rs.raf.dsrm.guild.MemberLeft
import rs.raf.dsrm.guild.MemberRoleChanged
import rs.raf.dsrm.guild.OwnerCannotLeave
import rs.raf.dsrm.guild.Permission
import java.security.SecureRandom
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

@Service
class GuildServis(
  private val jdbc: JdbcTemplate,
  private val dogadjaji: ApplicationEventPublisher,
) : Guild {

  @Transactional(propagation = Propagation.MANDATORY)
  override fun deleteGuild(userId: UUID, guildId: UUID) {
    // Kao pri uklanjanju člana, zajednica se zaključava pre bilo kog članstva (§7.2).
    val vlasnik = jdbc.queryForList("select owner_id from guild.guild where id = ? for update", UUID::class.java, guildId)
      .singleOrNull() ?: throw GuildNotFound()
    if (vlasnik != userId) throw Forbidden()
    val status = statusZaIzmenu(guildId, userId)
    val uloga = ulogaClana(guildId, userId) ?: throw Forbidden()
    if (!RolePolicy.canDeleteGuild(status, uloga)) throw Forbidden()

    // I napuštanje zaključava člana pre brisanja njegove uloge. Zadržavamo isti redosled brava.
    jdbc.queryForList("select user_id from guild.member where guild_id = ? for update", UUID::class.java, guildId)
    jdbc.update("delete from guild.member_role where guild_id = ?", guildId)
    jdbc.update("delete from guild.member where guild_id = ?", guildId)
    jdbc.update("delete from guild.channel where guild_id = ?", guildId)
    jdbc.update("delete from guild.role where guild_id = ?", guildId)
    // V12 kaskadno uklanja pozive. Potrošači dobijaju jednu objavu za celu zajednicu.
    jdbc.update("delete from guild.guild where id = ?", guildId)
    dogadjaji.publishEvent(GuildDeleted(guildId))
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun deleteChannel(userId: UUID, channelId: UUID) {
    val kanal = kanalZaIzmenu(userId, channelId)
    // DELETE čeka postojeće KEY SHARE brave. Posle brisanja pomeramo samo kanale iza njega.
    jdbc.update("delete from guild.channel where id = ?", channelId)
    dogadjaji.publishEvent(ChannelDeleted(kanal.guildId, channelId))
    pomeri(kanal.guildId, kanal.position + 1, Int.MAX_VALUE, -1)
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun updateChannel(userId: UUID, channelId: UUID, name: String?, position: Int?): ChannelSummary {
    val kanal = kanalZaIzmenu(userId, channelId)
    val novi = kanal.copy(name = name ?: kanal.name, position = position ?: kanal.position)
    if (novi == kanal) return kanal

    // Pri pomeranju unapred ostali idu mesto unazad, a u suprotnom smeru obrnuto.
    if (novi.position != kanal.position) {
      // Pozicije su uzastopne, pa traženo mesto već mora postojati.
      val postoji = jdbc.queryForList(
        "select id from guild.channel where guild_id = ? and position = ?", UUID::class.java, kanal.guildId, novi.position,
      ).isNotEmpty()
      if (!postoji) throw InvalidChannelPosition()
      if (novi.position < kanal.position) {
        pomeri(kanal.guildId, novi.position, kanal.position - 1, 1)
      } else {
        pomeri(kanal.guildId, kanal.position + 1, novi.position, -1)
      }
    }
    // Kombinovana izmena daje jednu objavu sa konačnim nazivom i pozicijom.
    jdbc.update(
      "update guild.channel set name = ?, position = ?, updated_at = now() where id = ?",
      novi.name, novi.position, channelId,
    )
    dogadjaji.publishEvent(ChannelUpdated(novi.guildId, channelId, novi.name, novi.position))
    return novi
  }

  /** Pomera samo zahvaćeni interval. RETURNING daje tačne podatke za objavu svakog promenjenog kanala. */
  private fun pomeri(guildId: UUID, od: Int, doPozicije: Int, korak: Int) {
    val promene = jdbc.query(
      """update guild.channel set position = position + ?, updated_at = now()
         where guild_id = ? and position between ? and ? returning id, name, position""",
      { red, _ ->
        ChannelUpdated(guildId, red.getObject("id", UUID::class.java), red.getString("name"), red.getInt("position"))
      },
      korak, guildId, od, doPozicije,
    )
    promene.forEach { dogadjaji.publishEvent(it) }
  }

  /** Prvi upit otkriva zajednicu. Posle čekanja na bravu ponovo čitamo trenutno stanje kanala. */
  private fun kanalZaIzmenu(userId: UUID, channelId: UUID): ChannelSummary {
    val g = jdbc.queryForList("select guild_id from guild.channel where id = ?", UUID::class.java, channelId)
      .singleOrNull() ?: throw ChannelNotFound()
    if (!zakljucajRedosled(g)) throw ChannelNotFound()
    if (!resolveForWrite(userId, g, Permission.CHANNEL_MANAGE)) throw Forbidden()
    return jdbc.query(
      "select type, name, position from guild.channel where id = ? and guild_id = ?",
      { red, _ -> ChannelSummary(channelId, g, red.getString("type"), red.getString("name"), red.getInt("position")) },
      channelId, g,
    ).singleOrNull() ?: throw ChannelNotFound()
  }

  // Pravo i stranica koriste isti snimak baze. Posle uklanjanja člana ovaj GET ne može videti nove kanale.
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  override fun listChannels(userId: UUID, guildId: UUID, before: Int?, limit: Int): ChannelPage {
    require(limit in 1..100 && (before == null || before >= 0))
    if (!resolve(userId, guildId, Permission.READ)) {
      if (jdbc.queryForList("select id from guild.guild where id = ?", UUID::class.java, guildId).isEmpty()) {
        throw GuildNotFound()
      }
      throw Forbidden()
    }
    // Jedan dodatni red razlikuje punu poslednju stranicu od stranice koja ima nastavak.
    val redovi = jdbc.query(
      """select id, type, name, position from guild.channel
         where guild_id = ? and position > ? order by position limit ?""",
      { red, _ ->
        ChannelSummary(
          red.getObject("id", UUID::class.java), guildId, red.getString("type"), red.getString("name"), red.getInt("position"),
        )
      },
      guildId, before ?: -1, limit + 1,
    )
    val stavke = redovi.take(limit)
    return ChannelPage(stavke, if (redovi.size > limit) stavke.last().position else null)
  }

  /** Čitanje bez brave za proveru postojanja i određivanje zajednice. */
  override fun getChannel(channelId: UUID): ChannelResult<ChannelInfo> =
    jdbc.query(
      "select guild_id, type, name from guild.channel where id = ?",
      { red, _ -> ChannelInfo(channelId, red.getObject("guild_id", UUID::class.java), red.getString("type"), red.getString("name")) },
      channelId,
    ).singleOrNull()?.let { ChannelResult.Found(it) } ?: ChannelResult.NotFound

  // FOR KEY SHARE zaustavlja brisanje, a dopušta promenu naziva i pozicije (§7.2).
  @Transactional(propagation = Propagation.MANDATORY)
  override fun lockChannelForWrite(channelId: UUID): ChannelResult<UUID> =
    jdbc.queryForList("select guild_id from guild.channel where id = ? for key share", UUID::class.java, channelId)
      .singleOrNull()?.let { ChannelResult.Found(it) } ?: ChannelResult.NotFound

  @Transactional(propagation = Propagation.MANDATORY)
  override fun create(ownerId: UUID, name: String): CreatedGuild {
    val guildId = noviId()
    jdbc.update("insert into guild.guild (id, name, owner_id) values (?, ?, ?)", guildId, name, ownerId)
    val vlasnik = dodajUlogu(guildId, Role.OWNER)
    dodajUlogu(guildId, Role.ADMINISTRATOR)
    dodajUlogu(guildId, Role.MEMBER)
    jdbc.update(
      "insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, 'active', now())",
      guildId, ownerId,
    )
    jdbc.update(
      "insert into guild.member_role (guild_id, user_id, role_id) values (?, ?, ?)",
      guildId, ownerId, vlasnik,
    )
    return CreatedGuild(guildId, dodajKanal(guildId, "opšte", 0).channelId)
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun createChannel(userId: UUID, guildId: UUID, name: String): ChannelSummary {
    if (!zakljucajRedosled(guildId)) throw GuildNotFound()
    if (!resolveForWrite(userId, guildId, Permission.CHANNEL_CREATE)) throw Forbidden()
    val pozicija = jdbc.queryForObject(
      "select coalesce(max(position), -1) + 1 from guild.channel where guild_id = ?", Int::class.java, guildId,
    )!!
    return dodajKanal(guildId, name, pozicija)
  }

  /** Jedan red zajednice štiti raspored kanala. Uzimamo ga pre člana i pre FK provere. */
  private fun zakljucajRedosled(guildId: UUID): Boolean =
    jdbc.queryForList("select id from guild.guild where id = ? for no key update", UUID::class.java, guildId).isNotEmpty()

  /** I početni kanal i naredni kanali nastaju zajedno sa svojom objavom. */
  private fun dodajKanal(guildId: UUID, name: String, position: Int): ChannelSummary {
    val kanal = ChannelCreated(guildId, noviId(), name, position)
    jdbc.update(
      "insert into guild.channel (id, guild_id, type, name, position) values (?, ?, 'text', ?, ?)",
      kanal.channelId, guildId, kanal.name, kanal.position,
    )
    dogadjaji.publishEvent(kanal)
    return ChannelSummary(kanal.channelId, guildId, "text", name, position)
  }

  override fun list(userId: UUID, before: UUID?, limit: Int): GuildPage {
    require(limit in 1..100)
    val redovi = jdbc.query(
      """select g.id, g.name from guild.guild g join guild.member m on m.guild_id = g.id
         where m.user_id = ? and m.status = 'active' and (?::uuid is null or g.id < ?)
         order by g.id desc limit ?""",
      { row, _ -> GuildSummary(row.getObject("id", UUID::class.java), row.getString("name")) },
      userId, before, before, limit + 1,
    )
    val stavke = redovi.take(limit)
    val sledeci = if (redovi.size > limit) stavke.last().guildId else null
    return GuildPage(stavke, sledeci)
  }

  override fun resolve(userId: UUID, guildId: UUID, action: Permission): Boolean {
    val odluke = jdbc.query(
      """select m.status, coalesce(bit_or(r.permissions), 0) as permissions
         from guild.member m
         left join guild.member_role mr using (guild_id, user_id)
         left join guild.role r on r.guild_id = mr.guild_id and r.id = mr.role_id
         where m.guild_id = ? and m.user_id = ?
         group by m.status""",
      { red, _ ->
        val status = MembershipStatus.valueOf(red.getString("status").uppercase())
        RolePolicy.isAllowed(status, red.getLong("permissions"), action)
      },
      guildId, userId,
    )
    return odluke.singleOrNull() ?: false
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun resolveForWrite(userId: UUID, guildId: UUID, action: Permission): Boolean {
    val clan = jdbc.queryForList(
      "select user_id from guild.member where guild_id = ? and user_id = ? for share",
      UUID::class.java, guildId, userId,
    )
    // Posle čekanja na bravu tek nova naredba vidi potvrđenu promenu uloge (READ COMMITTED, §7.2).
    return clan.isNotEmpty() && resolve(userId, guildId, action)
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun createInvite(userId: UUID, guildId: UUID, expiresAt: Instant?): Invite {
    // Redosled brava zajednica → član (§7.2). Upis poziva bi inače tek preko FK zaključao zajednicu, posle člana, pa bi
    // uklanjanje istog člana (zajednica FOR UPDATE → član) završilo u deadlock-u. Zajednice nema: pozivalac nije član.
    jdbc.queryForList("select id from guild.guild where id = ? for key share", UUID::class.java, guildId)
      .singleOrNull() ?: throw Forbidden()
    // Deljena brava člana drži pravo do commit-a: uklanjanje ili izlazak ne može proći između provere i upisa.
    if (!resolveForWrite(userId, guildId, Permission.INVITE_CREATE)) throw Forbidden()
    repeat(POKUSAJI_KODA) {
      val code = noviKod()
      val upisano = jdbc.update(
        """insert into guild.invite (code, guild_id, created_by, expires_at) values (?, ?, ?, ?)
           on conflict (code) do nothing""",
        code, guildId, userId, expiresAt?.let { Timestamp.from(it) },
      )
      if (upisano == 1) return Invite(code, expiresAt)
    }
    error("nijedan od $POKUSAJI_KODA nasumičnih kodova nije slobodan")
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun revokeInvite(userId: UUID, code: String) {
    val guildId = jdbc.queryForList("select guild_id from guild.invite where code = ?", UUID::class.java, code)
      .singleOrNull() ?: throw InviteInvalid()
    if (!resolveForWrite(userId, guildId, Permission.INVITE_CREATE)) throw Forbidden()
    // Upisuje se samo prvi opoziv; istekao poziv se takođe opoziva (T09, #26).
    jdbc.update(
      "update guild.invite set revoked_at = now(), updated_at = now() where code = ? and revoked_at is null",
      code,
    )
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun join(userId: UUID, code: String): JoinResult {
    val guildId = jdbc.queryForList(
      """select guild_id from guild.invite
         where code = ? and revoked_at is null and (expires_at is null or expires_at > now())""",
      UUID::class.java, code,
    ).singleOrNull() ?: throw InviteInvalid()
    // Serijalizuje ulazak sa brisanjem zajednice, koje drži FOR UPDATE nad istim redom (odluka 53).
    jdbc.queryForList("select id from guild.guild where id = ? for key share", UUID::class.java, guildId)
      .singleOrNull() ?: throw InviteInvalid()
    val upisan = jdbc.queryForList(
      """insert into guild.member (guild_id, user_id, status, joined_at) values (?, ?, 'active', now())
         on conflict (guild_id, user_id) do nothing returning user_id""",
      UUID::class.java, guildId, userId,
    ).isNotEmpty()
    // Drugi istovremeni ulazak ovde čeka commit prvog i zatim vidi aktivnog člana (§7.2 „Ponovni ulazak”).
    val status = statusZaIzmenu(guildId, userId)
    // Opoziv je mogao proći dok smo čekali zajednicu ili člana. Kao i revokeInvite, zaključavamo prvo člana,
    // pa poziv. FOR SHARE zadržava opoziv do kraja transakcije, a drugi ulasci mogu da koriste isti kod.
    // Rok je nepromenljiv i now() je isti u celoj transakciji. Greška poništava i eventualni INSERT člana.
    jdbc.queryForList(
      "select code from guild.invite where code = ? and guild_id = ? and revoked_at is null for share",
      String::class.java, code, guildId,
    ).singleOrNull() ?: throw InviteInvalid()
    if (!upisan && status == MembershipStatus.ACTIVE) {
      val uloga = ulogaClana(guildId, userId) ?: error("aktivan član bez uloge")
      return JoinResult(guildId, uloga.label, created = false)
    }
    if (!upisan) {
      jdbc.update(
        "update guild.member set status = 'active', joined_at = now(), updated_at = now() where guild_id = ? and user_id = ?",
        guildId, userId,
      )
    }
    jdbc.update(
      """insert into guild.member_role (guild_id, user_id, role_id)
         select guild_id, ?, id from guild.role where guild_id = ? and is_default""",
      userId, guildId,
    )
    dogadjaji.publishEvent(MemberJoined(guildId, userId))
    return JoinResult(guildId, Role.MEMBER.label, created = true)
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun leave(userId: UUID, guildId: UUID) {
    // Ponovljen izlazak čeka ovu bravu i zatim vidi `left` (§7.2, odluka 53).
    if (statusZaIzmenu(guildId, userId) != MembershipStatus.ACTIVE) throw Forbidden()
    if (ulogaClana(guildId, userId) == Role.OWNER) throw OwnerCannotLeave()
    izbaci(guildId, userId, "left")
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun removeMember(actorId: UUID, guildId: UUID, targetId: UUID) {
    // Pre provere prava i pre bilo kog člana: uklanjanje i brisanje zajednice čekaju isti red (§7.2).
    jdbc.queryForList("select id from guild.guild where id = ? for update", UUID::class.java, guildId)
      .singleOrNull() ?: throw GuildNotFound()
    // Sebe niko ne uklanja ovom rutom (cilj bi bio Vlasnik, Administrator koga uklanja samo Vlasnik, ili Član bez
    // `member.manage`), pa je ishod uvek 403. Odbija se pre brava nad članom, jer bi se isti red zaključao prvo
    // FOR SHARE, pa FOR UPDATE, a §7.2 zabranjuje prelaz na jaču bravu. Izlazak ide preko `members/me`.
    if (actorId == targetId) throw Forbidden()
    val akter = akterZaUpis(guildId, actorId)
    if (!RolePolicy.isAllowed(akter.status, akter.dozvole, Permission.MEMBER_MANAGE)) throw Forbidden()
    // Cilj koji nije aktivan je već van zajednice: uspeh bez upisa i događaja (T09, #26).
    if (statusZaIzmenu(guildId, targetId) != MembershipStatus.ACTIVE) return
    val cilj = ulogaClana(guildId, targetId) ?: error("aktivan član bez uloge")
    if (!RolePolicy.canRemoveMember(akter.status, akter.uloga ?: throw Forbidden(), cilj)) throw Forbidden()
    izbaci(guildId, targetId, "removed")
  }

  @Transactional(propagation = Propagation.MANDATORY)
  override fun changeRole(actorId: UUID, guildId: UUID, targetId: UUID, role: String): String {
    val nova = Role.byLabel(role)
    // Redosled brava zajednica → član (§7.2): promena uloge zaključava dva člana (pozivaoca pa cilj). Bez brave nad
    // zajednicom bi se ukrstila sa uklanjanjem ili drugom promenom uloge obrnutim redom članova. FOR NO KEY UPDATE
    // ne blokira FK provere ni ulazak (FOR KEY SHARE), a čeka uklanjanje i brisanje zajednice (FOR UPDATE).
    jdbc.queryForList("select id from guild.guild where id = ? for no key update", UUID::class.java, guildId)
      .singleOrNull() ?: throw Forbidden()
    // Sopstvenu ulogu niko ne menja (`RolePolicy.canChangeRole`), pa je ishod uvek 403. Odbija se pre brava nad
    // članom, jer bi se isti red zaključao prvo FOR SHARE, pa FOR UPDATE (§7.2).
    if (actorId == targetId) throw Forbidden()
    val akter = akterZaUpis(guildId, actorId)
    if (!RolePolicy.isAllowed(akter.status, akter.dozvole, Permission.MEMBER_MANAGE)) throw Forbidden()
    // Uloga se dodeljuje samo aktivnom članu; povratak ide samo preko poziva (T09, #26).
    if (statusZaIzmenu(guildId, targetId) != MembershipStatus.ACTIVE) throw Forbidden()
    val trenutna = ulogaClana(guildId, targetId) ?: error("aktivan član bez uloge")
    if (!RolePolicy.canChangeRole(akter.status, akter.uloga ?: throw Forbidden(), trenutna, nova)) throw Forbidden()
    // Ista uloga: prava se ne menjaju, pa nema upisa ni događaja (T09, #26).
    if (trenutna == nova) return trenutna.label
    jdbc.update("delete from guild.member_role where guild_id = ? and user_id = ?", guildId, targetId)
    jdbc.update(
      """insert into guild.member_role (guild_id, user_id, role_id)
         select guild_id, ?, id from guild.role where guild_id = ? and name = ?""",
      targetId, guildId, nova.label,
    )
    dogadjaji.publishEvent(MemberRoleChanged(guildId, targetId))
    return ulogaClana(guildId, targetId)!!.label
  }

  override fun sharesGuild(userIdA: UUID, userIdB: UUID): Boolean =
    jdbc.queryForObject(
      """select exists (
           select 1 from guild.member a join guild.member b on b.guild_id = a.guild_id
           where a.user_id = ? and b.user_id = ? and a.status = 'active' and b.status = 'active')""",
      Boolean::class.java, userIdA, userIdB,
    )!!

  /** Status člana pod bravom FOR UPDATE, za zahtev koji menja tog člana (§7.2); `null` ako nije član. */
  private fun statusZaIzmenu(guildId: UUID, userId: UUID): MembershipStatus? =
    jdbc.queryForList(
      "select status from guild.member where guild_id = ? and user_id = ? for update",
      String::class.java, guildId, userId,
    ).singleOrNull()?.let { MembershipStatus.valueOf(it.uppercase()) }

  /** Uloga člana, posebnom naredbom posle brave, da se vidi potvrđena promena (READ COMMITTED, §7.2). */
  private fun ulogaClana(guildId: UUID, userId: UUID): Role? =
    jdbc.queryForList(
      """select r.name from guild.member_role mr join guild.role r on r.guild_id = mr.guild_id and r.id = mr.role_id
         where mr.guild_id = ? and mr.user_id = ?""",
      String::class.java, guildId, userId,
    ).singleOrNull()?.let(Role::byLabel)

  private data class Akter(val status: MembershipStatus?, val uloga: Role?) {
    val dozvole: Long get() = uloga?.let(RolePolicy::permissionsOf) ?: 0L
  }

  /** Pozivalac zaštićenog upisa: deljena brava njegovog reda do commit-a, pa uloga novom naredbom (§7.2). */
  private fun akterZaUpis(guildId: UUID, userId: UUID): Akter {
    val status = jdbc.queryForList(
      "select status from guild.member where guild_id = ? and user_id = ? for share",
      String::class.java, guildId, userId,
    ).singleOrNull()?.let { MembershipStatus.valueOf(it.uppercase()) }
    return Akter(status, status?.let { ulogaClana(guildId, userId) })
  }

  /** Izlazak ili uklanjanje (§7.2): red ostaje kao `left`, uloga se briše, u istoj transakciji i `member.left`. */
  private fun izbaci(guildId: UUID, userId: UUID, reason: String) {
    jdbc.update(
      "update guild.member set status = 'left', updated_at = now() where guild_id = ? and user_id = ?",
      guildId, userId,
    )
    jdbc.update("delete from guild.member_role where guild_id = ? and user_id = ?", guildId, userId)
    dogadjaji.publishEvent(MemberLeft(guildId, userId, reason))
  }

  private fun dodajUlogu(guildId: UUID, role: Role): UUID {
    val id = noviId()
    jdbc.update(
      "insert into guild.role (id, guild_id, name, permissions, is_default) values (?, ?, ?, ?, ?)",
      id, guildId, role.label, RolePolicy.permissionsOf(role), role == Role.MEMBER,
    )
    return id
  }

  /** Kratak, nepredvidiv kod iz linka (§6.5), od 8+ znakova (§7.2): 12 slova i cifara, oko 71 bit. */
  private fun noviKod(): String = buildString(DUZINA_KODA) {
    repeat(DUZINA_KODA) { append(ZNACI_KODA[slucajno.nextInt(ZNACI_KODA.length)]) }
  }

  @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
  private fun noviId(): UUID = Uuid.generateV7().toJavaUuid()

  private companion object {
    const val DUZINA_KODA = 12
    const val POKUSAJI_KODA = 3
    const val ZNACI_KODA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    val slucajno = SecureRandom()
  }
}
