-- T18a · Scenario 2, završna provera ogleda: od deset istovremenih pokušaja
-- tačno jedan je promenio red, devet ih je promenilo nula, a red je u
-- stanju verifying bez razloga neuspeha.

\set ON_ERROR_STOP on

DO $guard$
BEGIN
    IF to_regclass('file.upload') IS NULL THEN
        RAISE EXCEPTION 'Missing file.upload; apply the T18a migration first';
    END IF;
END;
$guard$;

DO $prov$
DECLARE
    ukupno  bigint;
    uspesni bigint;
    nule    bigint;
    st      text;
    razlog  text;
BEGIN
    SELECT count(*),
           count(*) FILTER (WHERE promenjeno = 1),
           count(*) FILTER (WHERE promenjeno = 0)
      INTO ukupno, uspesni, nule
      FROM public.t18a_ogled_rezultat;

    IF ukupno <> 10 THEN
        RAISE EXCEPTION 'scenario 2: ogled je zabeležio % sesija, a pokrenuto je 10', ukupno;
    END IF;
    IF uspesni <> 1 OR nule <> 9 THEN
        RAISE EXCEPTION 'scenario 2: uspešnih prelaza % i bez promene %, a mora biti tačno 1 i 9', uspesni, nule;
    END IF;

    SELECT status, failure_reason
      INTO st, razlog
      FROM file.upload
     WHERE id = '018f0000-0000-7000-8000-000000000405';

    IF st <> 'verifying' OR razlog IS NOT NULL THEN
        RAISE EXCEPTION 'scenario 2: konačno stanje reda je (%, %), a mora (verifying, NULL)', st, coalesce(razlog, 'NULL');
    END IF;

    RAISE NOTICE 'PASS scenario 2: od deset uslovnih upisa tačno jedan prelaz';
END;
$prov$;
