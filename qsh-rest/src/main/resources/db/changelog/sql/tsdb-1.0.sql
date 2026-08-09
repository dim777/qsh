-- TimescaleDB partitioning + columnar compression for the raw QSH tables.
--
-- Kept OUT of changelog-*.sql on purpose: qsh-rest generates its jOOQ entities by
-- parsing those scripts with jOOQ's DDLDatabase meta-extension, whose SQL parser does
-- not understand create_hypertable()/timescaledb.compress. The codegen glob in
-- build.gradle.kts matches changelog-*.sql only, so this file runs under Liquibase but
-- is invisible to codegen — which is fine, because none of it changes the table shape.
--
-- Why bother: measured on one ticker-day of SBER (704k rows across the three streams),
-- plain Postgres was 232 MB; with these hypertables compressed it is ~16 MB (~14x).
-- Deals and auxinfo compress ~17x because every column is a typed integer; quotes
-- compress ~10x now that the book is int[] instead of jsonb.

-- Every timescaledb call below is schema-qualified with public. — the datasource url pins
-- currentSchema=md, so search_path is `md` alone and the extension's functions would not
-- resolve otherwise ("function by_range(unknown, interval) does not exist").
CREATE EXTENSION IF NOT EXISTS timescaledb WITH SCHEMA public;

-- Partition by trade_date, one chunk per day. trade_date is part of every primary key,
-- which Timescale requires: a unique index on a hypertable must include the
-- partitioning column.
SELECT public.create_hypertable('md.qsh_quote', public.by_range('trade_date', INTERVAL '1 day'), migrate_data => true);
SELECT public.create_hypertable('md.qsh_deal', public.by_range('trade_date', INTERVAL '1 day'), migrate_data => true);
SELECT public.create_hypertable('md.qsh_auxinfo', public.by_range('trade_date', INTERVAL '1 day'), migrate_data => true);

-- segmentby=security: one compressed batch per instrument, so a single-security read
-- never decompresses another's data. orderby=ts_ms,seq matches the replay order, which
-- is what makes the delta-of-delta encoding on the timestamps effective.
ALTER TABLE md.qsh_quote
    SET (timescaledb.compress, timescaledb.compress_segmentby = 'security', timescaledb.compress_orderby = 'ts_ms,seq');
ALTER TABLE md.qsh_deal
    SET (timescaledb.compress, timescaledb.compress_segmentby = 'security', timescaledb.compress_orderby = 'ts_ms,seq');
ALTER TABLE md.qsh_auxinfo
    SET (timescaledb.compress, timescaledb.compress_segmentby = 'security', timescaledb.compress_orderby = 'ts_ms,seq');

-- Compress on a delay, NOT immediately. Ingestion is idempotent by delete-then-insert
-- per (security, trade_date), and a compressed chunk will not accept that freely — so
-- recent days stay uncompressed and re-ingestable, and only settled history is
-- compressed. Consequence to be aware of: a day you have just ingested sits at full
-- size until the policy catches up (the background job runs on its own schedule).
-- To compress a specific day early:  SELECT compress_chunk(c) FROM show_chunks('md.qsh_quote', older_than => …) c;
SELECT public.add_compression_policy('md.qsh_quote', compress_after => INTERVAL '7 days');
SELECT public.add_compression_policy('md.qsh_deal', compress_after => INTERVAL '7 days');
SELECT public.add_compression_policy('md.qsh_auxinfo', compress_after => INTERVAL '7 days');
