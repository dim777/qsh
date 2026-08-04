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
-- ordinal in file order (from 0), which breaks ties for the non-unique ts_ms and
-- doubles as the idempotency key (re-ingest = delete-then-insert for a
-- (security, trade_date)). The (security, trade_date, ts_ms, seq) index is the
-- pagination key.

CREATE TABLE md.qsh_quote
(
    security   varchar(64) NOT NULL,
    trade_date date        NOT NULL,
    seq        int         NOT NULL,
    ts_ms      bigint      NOT NULL,          -- Unix epoch ms (QshRecord.timeMs)
    book       jsonb       NOT NULL,          -- {"bids":[{price,quantity}],"asks":[...],"bidVolume":..,"askVolume":..}
                                              -- jOOQ maps jsonb → org.jooq.JSONB; the repository stores/returns the
                                              -- blob opaquely (JSONB.valueOf / .data()), so there is no per-row
                                              -- parse. jsonb (not json) keeps it validated, normalised and
                                              -- GIN-indexable should we later query into the book.
    CONSTRAINT qsh_quote_pkey PRIMARY KEY (security, trade_date, seq)
);
CREATE INDEX qsh_quote_page_idx ON md.qsh_quote (security, trade_date, ts_ms, seq);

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
CREATE INDEX qsh_deal_page_idx ON md.qsh_deal (security, trade_date, ts_ms, seq);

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
CREATE INDEX qsh_auxinfo_page_idx ON md.qsh_auxinfo (security, trade_date, ts_ms, seq);
