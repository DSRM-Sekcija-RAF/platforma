-- T18a · Scenario 1 (glavni tok) i scenario 3 (istek čuva razlog i MIME tip).
-- Izvor: docs/MVP_arhitektura.md §6.7 (file.upload), §7.4 (tok otpremanja, stanja
--        otpremanja), odluke 47 i 51; issue #45.
-- Pokreće ga run-t18a.sh na svežoj bazi t18a_test (šemu file pravi runner,
-- u aplikaciji je to V1 iz T01).
--
-- Scenario 1: upis početka pamti obećane podatke; uslovni prelaz
--   pending → verifying menja tačno jedan red, tačno jednom.
-- Scenario 3: red sa rokom u prošlosti ne prelazi u verifying; istek se
--   evidentira kao expired + deadline_exceeded i čuva MIME tip.

\set ON_ERROR_STOP on

DO $guard$
BEGIN
    IF to_regclass('file.upload') IS NULL THEN
        RAISE EXCEPTION 'Missing file.upload; apply the T18a migration first';
    END IF;
END;
$guard$;

-- ============ Scenario 1: glavni tok ============

BEGIN;

-- početak otpremanja: prilog u razgovoru (target_folder_id ostaje prazan),
-- rok za complete je sat vremena od početka
INSERT INTO file.upload
    (id, guild_id, uploaded_by, expected_sha256, expected_size,
     file_name, mime_type, target_folder_id, status, expires_at)
VALUES
    ('018f0000-0000-7000-8000-000000000401',
     '018f0000-0000-7000-8000-000000000402',
     '018f0000-0000-7000-8000-000000000403',
     decode(repeat('ab', 32), 'hex'),
     1234567,
     'nedelja1.pdf',
     'application/pdf',
     NULL,
     'pending',
     now() + interval '1 hour');

DO $s1$
DECLARE
    promenjeno bigint;
    st        text;
    razlog    text;
    mime      text;
    ime       text;
    velicina  bigint;
BEGIN
    -- uslovni prelaz pending → verifying (§7.4, korak 6)
    UPDATE file.upload
       SET status = 'verifying', updated_at = now()
     WHERE id = '018f0000-0000-7000-8000-000000000401'
       AND status = 'pending'
       AND expires_at > now();
    GET DIAGNOSTICS promenjeno = ROW_COUNT;
    IF promenjeno <> 1 THEN
        RAISE EXCEPTION 'scenario 1: prvi prelaz promenio % redova, očekivano tačno 1', promenjeno;
    END IF;

    SELECT status, failure_reason, mime_type, file_name, expected_size
      INTO st, razlog, mime, ime, velicina
      FROM file.upload
     WHERE id = '018f0000-0000-7000-8000-000000000401';

    IF st <> 'verifying' THEN
        RAISE EXCEPTION 'scenario 1: status posle prelaza je %, a ne verifying', st;
    END IF;
    IF razlog IS NOT NULL THEN
        RAISE EXCEPTION 'scenario 1: failure_reason je % a mora ostati prazan', razlog;
    END IF;
    IF mime <> 'application/pdf' OR ime <> 'nedelja1.pdf' OR velicina <> 1234567 THEN
        RAISE EXCEPTION 'scenario 1: podaci nisu sačuvani (mime=%, ime=%, velicina=%)', mime, ime, velicina;
    END IF;

    -- ponovljeni isti uslovni prelaz menja nula redova (čuvar je status='pending')
    UPDATE file.upload
       SET status = 'verifying', updated_at = now()
     WHERE id = '018f0000-0000-7000-8000-000000000401'
       AND status = 'pending'
       AND expires_at > now();
    GET DIAGNOSTICS promenjeno = ROW_COUNT;
    IF promenjeno <> 0 THEN
        RAISE EXCEPTION 'scenario 1: ponovljeni prelaz promenio % redova, očekivano 0', promenjeno;
    END IF;

    RAISE NOTICE 'PASS scenario 1: upis pamti podatke, prelaz uspeva tačno jednom';
END;
$s1$;

COMMIT;

-- ============ Scenario 3: istek čuva razlog i MIME tip ============

BEGIN;

-- početak otpremanja čiji je rok već prošao: rok se namešta u prošlost,
-- da test ne čeka sat vremena
INSERT INTO file.upload
    (id, guild_id, uploaded_by, expected_sha256, expected_size,
     file_name, mime_type, target_folder_id, status, expires_at)
VALUES
    ('018f0000-0000-7000-8000-000000000404',
     '018f0000-0000-7000-8000-000000000402',
     '018f0000-0000-7000-8000-000000000403',
     decode(repeat('cd', 32), 'hex'),
     987654,
     'skica.png',
     'image/png',
     NULL,
     'pending',
     now() - interval '1 hour');

DO $s3$
DECLARE
    promenjeno bigint;
    st        text;
    razlog    text;
    mime      text;
    ime       text;
BEGIN
    -- istekli red ne sme da pređe u verifying (rok u WHERE čuvaru)
    UPDATE file.upload
       SET status = 'verifying', updated_at = now()
     WHERE id = '018f0000-0000-7000-8000-000000000404'
       AND status = 'pending'
       AND expires_at > now();
    GET DIAGNOSTICS promenjeno = ROW_COUNT;
    IF promenjeno <> 0 THEN
        RAISE EXCEPTION 'scenario 3: istekli red je promenjen (% redova), a prelaz mora promeniti 0', promenjeno;
    END IF;

    -- evidentiranje isteka: pending posle roka → expired + deadline_exceeded
    UPDATE file.upload
       SET status = 'expired', failure_reason = 'deadline_exceeded', updated_at = now()
     WHERE id = '018f0000-0000-7000-8000-000000000404'
       AND status = 'pending';
    GET DIAGNOSTICS promenjeno = ROW_COUNT;
    IF promenjeno <> 1 THEN
        RAISE EXCEPTION 'scenario 3: evidentiranje isteka promenilo % redova, očekivano 1', promenjeno;
    END IF;

    SELECT status, failure_reason, mime_type, file_name
      INTO st, razlog, mime, ime
      FROM file.upload
     WHERE id = '018f0000-0000-7000-8000-000000000404';

    IF st <> 'expired' OR razlog <> 'deadline_exceeded' THEN
        RAISE EXCEPTION 'scenario 3: stanje je (%, %), a mora (expired, deadline_exceeded)', st, coalesce(razlog, 'NULL');
    END IF;
    IF mime <> 'image/png' OR ime <> 'skica.png' THEN
        RAISE EXCEPTION 'scenario 3: istekao red ne čuva podatke (mime=%, ime=%)', mime, ime;
    END IF;

    RAISE NOTICE 'PASS scenario 3: istek čuva razlog i MIME tip';
END;
$s3$;

COMMIT;
