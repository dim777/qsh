import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("org.jooq.jooq-codegen-gradle")
    kotlin("jvm")
    kotlin("plugin.spring")
    kotlin("kapt")
}

val jooqVersion = "3.21.6"

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(25)) }
}

// jOOQ codegen via the DDLDatabase meta-extension. No live DB / docker needed:
// jOOQ parses our raw .sql migration scripts with its own POSTGRES-dialect parser
// and generates from the resulting schema. We use DDLDatabase (not LiquibaseDatabase
// like document-management-service) on purpose: LiquibaseDatabase runs the changelog
// on an embedded H2, which uppercases every unquoted identifier — that would emit
// CURRENCY/CODE and break our existing lowercase `md` Postgres schema at runtime.
// POSTGRES parsing keeps identifiers lowercase, matching the live DB.
jooq {
    configuration {
        generator {
            database {
                name = "org.jooq.meta.extensions.ddl.DDLDatabase"
                inputSchema = "md"
                recordVersionFields = "version"
                properties {
                    // The plain-SQL migrations, applied in alphanumeric order. jOOQ
                    // parses these directly — Liquibase is not invoked.
                    property {
                        key = "scripts"
                        value = "$projectDir/src/main/resources/db/changelog/sql/changelog-*.sql"
                    }
                    property {
                        key = "sort"
                        value = "alphanumeric"
                    }
                    // jOOQ interprets the DDL on an internal H2, which uppercases
                    // unquoted names. Fold everything back to lowercase so the
                    // generated identifiers match the live Postgres (schema `md`).
                    property {
                        key = "defaultNameCase"
                        value = "lower"
                    }
                    property {
                        key = "parseDialect"
                        value = "POSTGRES"
                    }
                }
                forcedTypes {
                    // md.qsh_quote.book is `jsonb` in Postgres, but DDLDatabase
                    // interprets the DDL on an internal H2 — which has no `jsonb`
                    // type and collapses it to `json`, so codegen would emit
                    // org.jooq.JSON. Force the built-in JSONB type back so the
                    // generated field matches the live column.
                    forcedType {
                        name = "JSONB"
                        // lowercase: defaultNameCase = lower (see above)
                        includeExpression = """md\.qsh_quote\.book"""
                    }
                }
                // We map `book` to jOOQ's native org.jooq.JSONB and no further: the
                // repository wraps/reads the JSON string via JSONB.valueOf / .data().
                // No userType on purpose — QshIngestService hand-builds the book JSON,
                // so keeping it an opaque blob avoids a parse + re-serialise per row on
                // the tick-volume ingest path. If we ever want typed access, add
                // `jsonConverter = true` (plus org.jooq:jooq-jackson-extensions) rather
                // than a custom `binding` class — a binding would have to be on the
                // codegen classpath, but src/main isn't compiled until AFTER
                // jooqCodegen runs.
            }
            generate {
                isJavaTimeTypes = true
                isDaos = true
            }
            target {
                packageName = "tech.ineb.qsh.entities"
                directory = layout.buildDirectory.dir("generated/jooq").get().asFile.path
            }
        }
    }
}

dependencies {
    // The pure-Kotlin QSH reader library lives in :qsh-lib and backs the REST API.
    implementation(project(":qsh-lib"))

    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.boot:spring-boot-starter-security")
    // Jackson 3 (tools.jackson) — Spring Boot 4.1's default. The Kotlin module is
    // what lets data classes like IngestRequest deserialise without a no-arg ctor.
    // NB: the Jackson 2 coordinate (com.fasterxml.jackson.*) would put a second,
    // unrelated Jackson on the classpath that Boot does not auto-configure.
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("io.projectreactor.kotlin:reactor-kotlin-extensions")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    // spring-boot-liquibase (not bare org.liquibase:liquibase-core) — in Boot 4 the
    // autoconfiguration lives in this per-technology module. With only liquibase-core
    // on the classpath there is no LiquibaseAutoConfiguration, so migrations are
    // silently skipped and the schema is never created.
    implementation("org.springframework.boot:spring-boot-liquibase")
    implementation("org.jooq:jooq:$jooqVersion")
    implementation("org.mapstruct:mapstruct:1.6.3")
    kapt("org.mapstruct:mapstruct-processor:1.6.3")
    runtimeOnly("org.postgresql:postgresql")

    // DDLDatabase meta-extension on the codegen classpath (jOOQ parses the raw
    // .sql scripts — no live DB / H2 / Liquibase needed).
    jooqCodegen("org.jooq:jooq-meta-extensions:$jooqVersion")

    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude(group = "org.junit.vintage", module = "junit-vintage-engine")
    }
    testImplementation("io.projectreactor:reactor-test")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

tasks.withType<KotlinCompile> {
    dependsOn(tasks.named("jooqCodegen"))
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
    }
}

sourceSets.main {
    java.srcDir(layout.buildDirectory.dir("generated/jooq"))
}
