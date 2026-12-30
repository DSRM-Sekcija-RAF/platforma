-- T18a · Scenario 2, jedna sesija ogleda: pokušava uslovni prelaz
-- pending → verifying nad istim redom kao i ostale sesije koje runner
-- pokreće istovremeno, pa svoj ishod (broj promenjenih redova, 0 ili 1)
-- upisuje u tabelu ishoda.

\set ON_ERROR_STOP on

DO $guard$
BEGIN
    IF to_regclass('file.upload') IS NULL THEN
        RAISE EXCEPTION 'Missing file.upload; apply the T18a migration first';
    END IF;
END;
$guard$;

DO $p$
DECLARE
    promenjeno bigint;
BEGIN
    UPDATE file.upload
       SET status = 'verifying', updated_at = now()
     WHERE id = '018f0000-0000-7000-8000-000000000405'
       AND status = 'pending'
       AND expires_at > now();
    GET DIAGNOSTICS promenjeno = ROW_COUNT;

    INSERT INTO public.t18a_ogled_rezultat (promenjeno) VALUES (promenjeno);
END;
$p$;
