-- T18a · Scenario 2, priprema ogleda: jedan pending red + tabela ishoda.
-- Deset paralelnih sesija (t18a_ogled.sql, pokreće ih runner istovremeno)
-- pokušaće isti uslovni prelaz nad istim redom; svaka upisuje koliko je
-- redova promenila. Ishode prebrojava t18a_ogled_provera.sql.
-- Izvor: §7.4 „Stanja otpremanja" i odluka 47; issue #45.

\set ON_ERROR_STOP on

DO $guard$
BEGIN
    IF to_regclass('file.upload') IS NULL THEN
        RAISE EXCEPTION 'Missing file.upload; apply the T18a migration first';
    END IF;
END;
$guard$;

BEGIN;

-- ishodi ogleda: po jedan red po sesiji, vrednost 0 ili 1
CREATE TABLE IF NOT EXISTS public.t18a_ogled_rezultat (
    promenjeno bigint NOT NULL
);
TRUNCATE public.t18a_ogled_rezultat;

-- jedan pending red sa rokom koji važi
INSERT INTO file.upload
    (id, guild_id, uploaded_by, expected_sha256, expected_size,
     file_name, mime_type, target_folder_id, status, expires_at)
VALUES
    ('018f0000-0000-7000-8000-000000000405',
     '018f0000-0000-7000-8000-000000000402',
     '018f0000-0000-7000-8000-000000000403',
     decode(repeat('ef', 32), 'hex'),
     555555,
     'izvestaj.pdf',
     'application/pdf',
     NULL,
     'pending',
     now() + interval '15 minutes');

COMMIT;
