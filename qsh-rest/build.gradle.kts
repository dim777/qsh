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
// POSTGRES parsing keeps identifiers lowercase, matching the live DB. Config ported
// from the old jooqConfiguration.xml.
jooq {
    configuration {
        generator {
            database {
                name = "org.jooq.meta.extensions.ddl.DDLDatabase"
                inputSchema = "md"
                recordVersionFields = "version"
                properties {
                    // The plain-SQL migrations (skip changelog-test-*.sql), applied
                    // in order. jOOQ parses these directly — Liquibase is not invoked.
                    property {
                        key = "scripts"
                        value = "$projectDir/src/main/resources/db/changelog/sql/changelog-0.*.sql"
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
                // NB: the old jooqConfiguration.xml had a jsonb → JsonElement forced
                // type (tech.ineb.qsh.utils.PostgresJSONGsonBinding), but this schema
                // has no json/jsonb columns, so it matched nothing. Re-add a
                // forcedTypes { } block here if a jsonb column is introduced.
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
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("io.projectreactor.kotlin:reactor-kotlin-extensions")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    implementation("org.liquibase:liquibase-core")
    implementation("org.jooq:jooq:$jooqVersion")
    implementation("com.google.code.gson:gson:2.11.0")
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
