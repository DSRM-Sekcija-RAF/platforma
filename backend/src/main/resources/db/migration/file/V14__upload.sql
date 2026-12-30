-- T18a · Otpremanje u toku: file.upload.
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.upload) i §7.4 (tok otpremanja,
--        stanja otpremanja), odluke 47 i 51; issue #45.
-- Šemu file pravi V1 iz T01; folderi su iz V4 (T17a), blob/resurs/verzija iz
-- V7 i folder_item iz V8 (T19a). Ova migracija dodaje samo tabelu upload.
--
-- Jedan red po otpremanju: šta je obećano (heš, veličina, ime, MIME tip),
-- kuda ide (ciljni folder), dokle važi (expires_at) i u kom je stanju.
-- id postaje resource.id pri finalizaciji (§6.7); redovi se ne brišu, pa su
-- istorija otpremanja i izvor failure_reason-a koji korisnik čita statusom.
--
-- Statusi i prelazi su iz §7.4: pending → verifying (prvi uslovni UPDATE iz
-- complete-a, T18), verifying → completed/expired (verifikacija, T19),
-- pending → expired kad se istek utvrdi pri pristupu. Svaki prelaz je
-- uslovni UPDATE iz prethodnog stanja, pa od konkurentnih poziva uspeva
-- tačno jedan (odluka 47).
--
-- mime_type je NOT NULL: čuva se i u isteklim redovima, jer se iz njega
-- obnavlja potpisani URL i čita tip obećanog fajla (§6.7, §7.4 korak 5).
--
-- target_folder_id je veza po id-ju bez FK (odluka 51): redovi upload se ne
-- brišu, pa bi FK zauvek sprečio brisanje foldera koji je bio cilj
-- otpremanja, a ishod target_folder_missing ne bi bio moguć; postojanje
-- foldera proverava aplikacija na početku i pri finalizaciji.
-- guild_id i uploaded_by nemaju FK: guild.guild i users.profile su u drugim
-- šemama, a moduli nemaju FK preko granice šeme (§6.9).

CREATE TABLE file.upload (
  id               uuid NOT NULL,
  guild_id         uuid NOT NULL,
  uploaded_by      uuid NOT NULL,
  expected_sha256  bytea NOT NULL,
  expected_size    bigint NOT NULL,
  file_name        text NOT NULL,
  mime_type        text NOT NULL,
  target_folder_id uuid,
  status           text NOT NULL,
  failure_reason   text,
  expires_at       timestamptz NOT NULL,
  created_at       timestamptz NOT NULL DEFAULT now(),
  updated_at       timestamptz NOT NULL DEFAULT now(),

  CONSTRAINT upload_pk PRIMARY KEY (id),

  -- dozvoljena stanja otpremanja (§6.7); expired pokriva istek i neuspelu
  -- verifikaciju, razliku nosi failure_reason (odluka 47)
  CONSTRAINT upload_status_check
    CHECK (status IN ('pending', 'verifying', 'completed', 'expired')),

  CONSTRAINT upload_failure_reason_check
    CHECK (failure_reason IN ('deadline_exceeded', 'size_mismatch', 'hash_mismatch',
                              'content_missing', 'access_revoked', 'target_folder_missing')),

  -- razlog postoji samo za expired, a za expired je obavezan (§6.7)
  CONSTRAINT upload_status_razlog_check
    CHECK ((status = 'expired') = (failure_reason IS NOT NULL))
);
