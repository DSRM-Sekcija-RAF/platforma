-- T20a · Indeks za upit „ko sve pokazuje na ovaj blob?” (§6.11 „reference na blob”).
--
-- FK resource_version_blob_fk (V7) ne pravi indeks sam od sebe, a upiti koji
-- traže resource_version po blob_sha256 su deo svakog čišćenja bloba:
--   * odluka 49 (resource.deleted): provera referenci pod bravom reda blob;
--   * odluka 57: isti upit u čišćenju posle odbijene finalizacije;
--   * guild.deleted, korak 2 (§7.4): za svaki red blob bez referenci.
-- Bez indeksa svaki takav upit čita celu tabelu resource_version.

CREATE INDEX resource_version_blob_sha256_idx ON file.resource_version (blob_sha256);
