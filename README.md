# qsh — QScalp History (QSH v4) reader

Gradle multi-module project:

| Module      | Type                     | Purpose                                                        |
|-------------|--------------------------|---------------------------------------------------------------|
| `qsh-lib`   | pure Kotlin library      | QSH v4 binary reader (Quotes / Deals / AuxInfo). No Spring. Consumed by `qsh-rest`. |
| `qsh-rest`  | Spring Boot REST API     | Ingests QSH day files into Postgres and serves them paginated for backtesting. Depends on `qsh-lib`. |

The Python backtester (`agent-model-v02/src/engine/backtest`) talks to `qsh-rest`
over HTTP (`RestTickSource`) — it never touches the binary format directly.

## Toolchain

- Kotlin **2.3.21**, Gradle **9.1.0**, JDK toolchain **25**.
- `qsh-lib` emits **Java 21 bytecode** while compiling on the JDK 25 toolchain.
- `qsh-rest` targets Java 25, Spring Boot **4.1.0**.

> Kotlin < 2.2 (e.g. 2.1.0) **cannot** run on JDK 25 — its compiler crashes reading
> the JDK 25 module image (`CoreJrtFileSystem`). 2.3.21 fixes this.

## qsh-lib — the reader

Ported from the C# QScalp reference (`/prj/qsh_example/QScalp`). Public API:

```kotlin
QshReader.open("SBER.2024-02-16.Quotes.qsh").use { r ->
    while (true) {
        val rec = r.read() ?: break        // QshRecord(timeMs = Unix ms, type, data)
        when (rec.type) {
            StreamType.QUOTES   -> rec.data as List<Quote>   // full book snapshot
            StreamType.DEALS    -> rec.data as Deal
            StreamType.AUX_INFO -> rec.data as AuxInfo
            else -> {}
        }
    }
}
```

Format details handled: LEB128/ULEB128 varints, the "growing" delta codec, .NET
`BinaryReader` strings/Int64/Double, gzip/deflate container framing, the
`"QScalp History Data"` signature, and .NET-ticks → Unix-ms conversion
(`− 62_135_596_800_000` ms).

`qsh-rest` uses this reader in `QshIngestService` to parse downloaded files and
persist rows; see below and `agent-model-v02/src/engine/backtest/QSH.md` for the
ingest → page → backtest flow.

> **Prices** are the exchange's raw integer representation. Per-instrument scaling
> to roubles (MINSTEP / STEPPRICE) is applied downstream in the strategy's
> instrument spec.

## qsh-rest — ingest + serve

Downloads a day's QSH files for named securities from the QScalp mirror
(`erinrv.qscalp.ru`), parses them with `qsh-lib`, and stores rows in Postgres
(schema `md`: `qsh_quote` / `qsh_deal` / `qsh_auxinfo`). Then serves them paginated.

```
POST /qsh/ingest            {date, securities[], streams?}   → download+parse+store (idempotent)
GET  /qsh/meta              ?security&date&stream            → {count, minTsMs, maxTsMs}
GET  /qsh/{quotes|deals|auxinfo}?security&date&page&size     → time-ordered event pages
```

```bash
docker compose -f docker/docker-compose.yml up -d      # Postgres; Liquibase migrates on boot
export QSH_API_KEY=$(uuidgen | tr 'A-Z' 'a-z')         # required — see Authentication
./gradlew :qsh-rest:bootRun
curl -XPOST localhost:8080/qsh/ingest \
     -H "X-API-Key: $QSH_API_KEY" -H 'Content-Type: application/json' \
     -d '{"date":"2026-07-23","securities":["SiU6"]}'
```

### Authentication

Every route is behind a single static API key (Spring Security, reactive filter chain
in `config/SecurityConfig.kt`). Callers present it in the **`X-API-Key`** header;
anything else gets a bare `401` with no body.

```bash
export QSH_API_KEY=$(uuidgen | tr 'A-Z' 'a-z')   # any UUID
curl -H "X-API-Key: $QSH_API_KEY" 'localhost:8080/qsh/meta?security=SiU6&date=2026-07-23'
```

- The key comes from the **`QSH_API_KEY`** environment variable (`qsh.security.api-key`).
- **There is no default and no fallback**: if it is unset or not a UUID the application
  refuses to start, so a misconfigured deploy fails loudly instead of booting wide open.
- Comparison is constant-time (`MessageDigest.isEqual`) so a wrong key cannot be
  recovered byte-by-byte from response timing. Rejected values are never logged.
- Stateless — no session/cookie is created, so each request is authenticated on its own
  and CSRF protection is unnecessary (the credential is an explicit header, not a cookie).

> This is coarse, single-tenant authentication: one shared key, no per-caller identity,
> no rotation, no rate limiting. It keeps the service off the open internet; it is not a
> substitute for OAuth/mTLS if the API ever gains multiple consumers or a blast radius
> worth segmenting. Serve over TLS — the key travels in a plaintext header.

## Build

```bash
./gradlew :qsh-lib:build          # library + tests (validated against real SBER fixtures)
./gradlew :qsh-rest:bootRun       # REST API — needs GH Packages auth (see below)
```

### Building qsh-rest (jOOQ codegen)

`qsh-rest` uses the **official `org.jooq.jooq-codegen-gradle` plugin** (3.21.6),
resolved from the Gradle Plugin Portal — no GitHub-Packages token needed.

Codegen needs **no live DB and no docker**. jOOQ's `DDLDatabase` meta-extension
parses the raw `.sql` migration scripts directly (with its `POSTGRES` parser) and
generates from the resulting schema:

```bash
./gradlew :qsh-rest:jooqCodegen     # generates into build/generated/jooq
./gradlew :qsh-rest:build
```

`jooqCodegen` runs automatically before Kotlin compilation. It reads
`src/main/resources/db/changelog/sql/changelog-*.sql` in alphanumeric order. All
codegen settings (schema `md`, `recordVersionFields = version`, DAOs, java-time,
forced types) live in `qsh-rest/build.gradle.kts` — there is no `jooqConfiguration.xml`.

### The `jsonb` forced type

`md.qsh_quote.book` is `jsonb`. `DDLDatabase` interprets the DDL on an internal
**H2**, which has no `jsonb` type and collapses it to `json` — so codegen would emit
`org.jooq.JSON` for a column that is really `jsonb`. A `forcedType { name = "JSONB" }`
on `md\.qsh_quote\.book` forces the built-in type back.

We stop at jOOQ's native `org.jooq.JSONB` and do **not** map `book` to a user type:
`QshIngestService` hand-builds the book JSON, so keeping it an opaque blob
(`JSONB.valueOf` / `.data()`) avoids a parse + re-serialise per row on the
tick-volume ingest path. For typed access later, prefer `jsonConverter = true` (plus
`org.jooq:jooq-jackson-extensions`) over a custom `binding` class — a binding would
have to be on the codegen classpath, but `src/main` isn't compiled until *after*
`jooqCodegen` runs.

**Why `DDLDatabase`, not `LiquibaseDatabase`** (which document-management-service
uses): `LiquibaseDatabase` executes the changelog on an embedded **H2**, which
uppercases every unquoted identifier — it would emit `CURRENCY`/`CODE` and break
qsh's existing lowercase `md` Postgres schema at runtime. `DDLDatabase` with
`parseDialect = POSTGRES` + `defaultNameCase = lower` keeps identifiers lowercase,
matching the live database. (doc-service can use `LiquibaseDatabase` because its
generated code embraces H2's uppercase casing — note its all-uppercase
`includeExpression` regexes.)

> ⚠️ The previous single-module `settings.gradle.kts` contained a **hardcoded GitHub
> PAT**. It has been removed (and is no longer needed). **Revoke that token.**
