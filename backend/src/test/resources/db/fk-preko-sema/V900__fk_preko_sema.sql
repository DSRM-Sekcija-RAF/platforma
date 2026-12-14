-- Samo za kontrolni test A4 (FkIzmedjuSemaTest): namerna povreda §6.9, strani ključ iz šeme users u šemu auth.
-- Nije u db/migration; test je dodaje kao posebnu lokaciju, pa je aplikacija nikad ne primenjuje.
CREATE TABLE users.probna_veza (
    account_id uuid REFERENCES auth.account (id)
);
