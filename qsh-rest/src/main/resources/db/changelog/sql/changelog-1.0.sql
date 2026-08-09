CREATE SCHEMA IF NOT EXISTS "md";

-- ── reference / instrument data ───────────────────────────────────────────────

CREATE TABLE md.currency
(
    id           uuid         NOT NULL,
    code         varchar(3)   NOT NULL UNIQUE,
    name         varchar(255) NOT NULL,
    numeric_code int8,
    CONSTRAINT currencies_pkey
        PRIMARY KEY (id)
);
COMMENT
    ON COLUMN md.currency.code IS 'alphabetic code';
CREATE TABLE md.country
(
    id        uuid NOT NULL,
    code      int8 NOT NULL UNIQUE,
    name      varchar(255),
    full_name text,
    alpha2    varchar(255),
    alpha3    varchar(255),
    CONSTRAINT countries_pkey
        PRIMARY KEY (id)
);
CREATE TABLE md.stock
(
    id   uuid         NOT NULL,
    code varchar(255) NOT NULL UNIQUE,
    name text,
    CONSTRAINT stocks_pkey
        PRIMARY KEY (id)
);
CREATE TABLE md.equity
(
    id          uuid         NOT NULL,
    code        varchar(255) NOT NULL UNIQUE,
    name        text,
    commission  numeric(19, 4),
    step        numeric(19, 4),
    active      numeric(19, 4),
    version     int4,
    currency_id uuid         NOT NULL,
    country_id  uuid         NOT NULL,
    stock_id    uuid         NOT NULL,
    CONSTRAINT equities_pkey
        PRIMARY KEY (id)
);

-- ── normalised market data ────────────────────────────────────────────────────

CREATE TABLE md."order"
(
    id           uuid           NOT NULL,
    volume       numeric(19, 4) NOT NULL,
    price        numeric(19, 4) NOT NULL,
    amount       numeric(19, 4) NOT NULL,
    order_type   int            NOT NULL,
    order_status int            NOT NULL,
    created      timestamp      NOT NULL,
    equity_id    uuid           NOT NULL,
    version      int4,
    CONSTRAINT orders_pkey
        PRIMARY KEY (id),
    CONSTRAINT CK_order_type
        CHECK (order_type IN (0, 1, 2, 3, 4, 5, 6, 7, 8)),
    CONSTRAINT CK_order_status
        CHECK (order_status IN (0, 1))
);
CREATE TABLE md.quote
(
    id         uuid           NOT NULL,
    "open"     numeric(19, 4) NOT NULL,
    high       numeric(19, 4) NOT NULL,
    low        numeric(19, 4) NOT NULL,
    "close"    numeric(19, 4) NOT NULL,
    time       timestamp      NOT NULL,
    time_frame int            NOT NULL,
    equity_id  uuid           NOT NULL,
    version    int4,
    CONSTRAINT quotes_pkey
        PRIMARY KEY (id),
    CONSTRAINT CK_time_frame
        CHECK (time_frame IN (0, 1, 2, 3, 4, 5, 6, 7))
);
CREATE TABLE md.tick
(
    id        uuid           NOT NULL,
    ask       numeric(19, 4) NOT NULL,
    bid       numeric(19, 4) NOT NULL,
    volume    int8           NOT NULL,
    time      timestamp      NOT NULL,
    equity_id uuid           NOT NULL,
    CONSTRAINT ticks_pkey
        PRIMARY KEY (id)
);
CREATE TABLE md.order_book
(
    id        uuid                     NOT NULL,
    equity_id uuid                     NOT NULL,
    time      timestamp with time zone NOT NULL,
    PRIMARY KEY (id)
);
CREATE TABLE md.ask_price
(
    id      uuid           NOT NULL,
    volume  int8,
    price   numeric(19, 5) NOT NULL,
    version int4,
    PRIMARY KEY (id)
);
CREATE TABLE md.ask_price_order_book
(
    ask_price_id  uuid NOT NULL,
    order_book_id uuid NOT NULL,
    PRIMARY KEY (ask_price_id,
                 order_book_id)
);
CREATE TABLE md.bid_price
(
    id      uuid           NOT NULL,
    volume  int8,
    price   numeric(19, 5) NOT NULL,
    version int4,
    PRIMARY KEY (id)
);
CREATE TABLE md.bid_price_order_book
(
    bid_price_id  uuid NOT NULL,
    order_book_id uuid NOT NULL,
    PRIMARY KEY (bid_price_id,
                 order_book_id)
);

ALTER TABLE md."order"
    ADD CONSTRAINT FKorders661644 FOREIGN KEY (equity_id) REFERENCES md.equity (id);
ALTER TABLE md.quote
    ADD CONSTRAINT FKquote115834 FOREIGN KEY (equity_id) REFERENCES md.equity (id);
ALTER TABLE md.tick
    ADD CONSTRAINT FKticks788156 FOREIGN KEY (equity_id) REFERENCES md.equity (id);
ALTER TABLE md.equity
    ADD CONSTRAINT FKequities187020 FOREIGN KEY (currency_id) REFERENCES md.currency (id);
ALTER TABLE md.equity
    ADD CONSTRAINT FKequities215282 FOREIGN KEY (country_id) REFERENCES md.country (id);
ALTER TABLE md.equity
    ADD CONSTRAINT FKequities433591 FOREIGN KEY (stock_id) REFERENCES md.stock (id);
ALTER TABLE md.order_book
    ADD CONSTRAINT FKorder_book810251 FOREIGN KEY (equity_id) REFERENCES md.equity (id);
ALTER TABLE md.ask_price_order_book
    ADD CONSTRAINT FKask_price_719359 FOREIGN KEY (ask_price_id) REFERENCES md.ask_price (id);
ALTER TABLE md.ask_price_order_book
    ADD CONSTRAINT FKask_price_480822 FOREIGN KEY (order_book_id) REFERENCES md.order_book (id);
ALTER TABLE md.bid_price_order_book
    ADD CONSTRAINT FKbid_price_145280 FOREIGN KEY (bid_price_id) REFERENCES md.bid_price (id);
ALTER TABLE md.bid_price_order_book
    ADD CONSTRAINT FKbid_price_989569 FOREIGN KEY (order_book_id) REFERENCES md.order_book (id);

-- ── raw QSH ingestion tables ──────────────────────────────────────────────────
-- One row per QSH record. Keyed by (security, trade_date, seq): seq is the record
-- ordinal in file order (from 0) and doubles as the idempotency key (re-ingest =
-- delete-then-insert for a (security, trade_date)).
--
-- There is deliberately NO (…, ts_ms, seq) index. QSH writes records in time order,
-- so ts_ms is monotonically non-decreasing in seq — verified on a full ticker-day
-- (0 of 231,984 rows out of order) — which makes ORDER BY seq equivalent to
-- ORDER BY ts_ms, seq and lets the primary key serve pagination. The extra index
-- cost 11 MB per table per ticker-day for nothing.
--
-- These are TimescaleDB hypertables; see tsdb-1.0.sql for the partitioning and
-- columnar compression, which is where the real space saving comes from.

-- The order book is stored as four parallel int arrays rather than one jsonb blob.
-- Measured on a ticker-day of SBER (231,985 snapshots, ~40 levels each): jsonb cost
-- 146 MB raw / 24 MB compressed, these arrays cost 115 MB raw / 11 MB compressed.
-- Two reasons: jsonb repeats the "price"/"quantity" key names 40x per row, and it is
-- an opaque blob to Timescale's per-column typed compression. Arrays are index-aligned
-- (bid_prices[i] pairs with bid_qtys[i]) and already in wire order: bids descending by
-- price, asks ascending, i.e. element 0 is the best level on each side. Side totals are
-- derived by summing on read, not stored.
CREATE TABLE md.qsh_quote
(
    security   varchar(64) NOT NULL,
    trade_date date        NOT NULL,
    seq        int         NOT NULL,
    ts_ms      bigint      NOT NULL,          -- Unix epoch ms (QshRecord.timeMs)
    bid_prices int[]       NOT NULL,          -- raw exchange integer prices, best-first
    bid_qtys   int[]       NOT NULL,          -- positive quantities, aligned with bid_prices
    ask_prices int[]       NOT NULL,
    ask_qtys   int[]       NOT NULL,
    CONSTRAINT qsh_quote_pkey PRIMARY KEY (security, trade_date, seq)
);

CREATE TABLE md.qsh_deal
(
    security      varchar(64) NOT NULL,
    trade_date    date        NOT NULL,
    seq           int         NOT NULL,
    ts_ms         bigint      NOT NULL,       -- Deal.timeMs
    deal_id       bigint      NOT NULL,       -- Deal.id (exchange trade id)
    side          varchar(8)  NOT NULL,       -- BUY | SELL | UNKNOWN
    price         bigint      NOT NULL,       -- raw exchange integer price
    volume        bigint      NOT NULL,       -- Deal.volume (quantity)
    open_interest bigint      NOT NULL,
    CONSTRAINT qsh_deal_pkey PRIMARY KEY (security, trade_date, seq)
);

CREATE TABLE md.qsh_auxinfo
(
    security      varchar(64)      NOT NULL,
    trade_date    date             NOT NULL,
    seq           int              NOT NULL,
    ts_ms         bigint           NOT NULL,
    price         bigint           NOT NULL,
    ask_total     bigint           NOT NULL,
    bid_total     bigint           NOT NULL,
    open_interest bigint           NOT NULL,
    hi_limit      bigint           NOT NULL,
    lo_limit      bigint           NOT NULL,
    deposit       double precision NOT NULL,
    rate          double precision NOT NULL,
    message       text             NOT NULL DEFAULT '',
    CONSTRAINT qsh_auxinfo_pkey PRIMARY KEY (security, trade_date, seq)
);
