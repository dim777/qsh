# qsh — QScalp History (QSH v4) reader

Gradle multi-module project:

| Module      | Type                     | Purpose                                                        |
|-------------|--------------------------|---------------------------------------------------------------|
| `qsh-lib`   | pure Kotlin library      | QSH v4 binary reader (Quotes / Deals / AuxInfo). No Spring. Consumed by the Python backtester (`agent-model-v02/src/engine/backtest`) via GraalPy, and by `qsh-rest`. |
| `qsh-rest`  | Spring Boot REST API     | HTTP surface for reading QSH files. Depends on `qsh-lib`.     |

## Toolchain

- Kotlin **2.3.21**, Gradle **9.1.0**, JDK toolchain **25**.
- `qsh-lib` emits **Java 21 bytecode** (so it loads under GraalPy / GraalVM 21+),
  while compiling on the JDK 25 toolchain.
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

### Backtest facade

`tech.ineb.qsh.backtest.QshBacktestReader` merges a Quotes file + a Deals file
into one time-ordered JSON event stream consumed by `engine/backtest/qsh_source.py`:

```kotlin
QshBacktestReader(quotesPath, dealsPath, "SBER", "TQBR").use { r ->
    var line = r.nextJson(); while (line != null) { /* ... */ line = r.nextJson() }
}
```

CLI (writes a `.jsonl` for CPython replay via `JsonlTickSource`):

```
./gradlew :qsh-lib:run --args "SBER.Quotes.qsh SBER.Deals.qsh out.jsonl"
# or, on the built jar:
java -cp qsh-lib.jar tech.ineb.qsh.backtest.QshBacktestReader SBER.Quotes.qsh SBER.Deals.qsh out.jsonl
```

> **Prices** are emitted as the exchange's raw integer representation. Per-instrument
> scaling to roubles (MINSTEP / STEPPRICE) is applied downstream in the strategy's
> instrument spec.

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
`src/main/resources/db/changelog/sql/changelog-0.*.sql` (the `changelog-test-*.sql`
is skipped), preserving the ported settings from the old `jooqConfiguration.xml`
(schema `md`, `recordVersionFields = version`, DAOs, java-time).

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
