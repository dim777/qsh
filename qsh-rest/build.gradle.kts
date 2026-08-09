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
val testcontainersVersion = "1.21.3"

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
                // No forcedTypes needed: the order book is four int[] columns, which
                // DDLDatabase and Postgres agree on (jOOQ generates Integer[]). The
                // previous `book jsonb` column DID need one — DDLDatabase interprets the
                // DDL on an internal H2, which has no jsonb type and collapses it to
                // json — so if a jsonb column ever comes back, force it with
                // `forcedType { name = "JSONB"; includeExpression = ... }`.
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
    // The QSH v4 reader lives in this module (package tech.ineb.qsh.reader) —
    // no separate qsh-lib dependency.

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
    testImplementation(kotlin("test"))
    // Real Postgres for the repository round-trip: the int[] <-> IntArray binding and the
    // migration scripts (including the TimescaleDB one) cannot be verified against a mock.
    // Explicit version: Spring Boot 4's BOM does not manage the testcontainers artifacts.
    testImplementation("org.testcontainers:postgresql:$testcontainersVersion")
    testImplementation("org.testcontainers:junit-jupiter:$testcontainersVersion")
    testRuntimeOnly("org.postgresql:postgresql")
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
