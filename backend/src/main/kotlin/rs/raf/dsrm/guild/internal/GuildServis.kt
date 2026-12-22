package rs.raf.dsrm.guild.internal

import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import rs.raf.dsrm.guild.ChannelCreated
import rs.raf.dsrm.guild.CreatedGuild
import rs.raf.dsrm.guild.Forbidden
import rs.raf.dsrm.guild.Guild
import rs.raf.dsrm.guild.GuildNotFound
import rs.raf.dsrm.guild.GuildPage
import rs.raf.dsrm.guild.GuildSummary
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
    val kanal = ChannelCreated(guildId, noviId(), "opšte", 0)
    jdbc.update(
      "insert into guild.channel (id, guild_id, type, name, position) values (?, ?, 'text', ?, ?)",
      kanal.channelId, guildId, kanal.name, kanal.position,
    )
    dogadjaji.publishEvent(kanal)
    return CreatedGuild(guildId, kanal.channelId)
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
