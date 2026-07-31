import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    `java-library`
    application
}

application {
    // QSH → JSONL converter CLI (see README). Also usable as a plain library.
    mainClass.set("tech.ineb.qsh.backtest.QshBacktestReader")
}

// Build/compile on JDK 25 (the compiler runs on the toolchain JVM), but emit
// Java 21 bytecode so the library still loads under GraalPy / GraalVM 21+ during
// backtesting. Java and Kotlin targets must match or Gradle rejects the build.
java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(25)) }
    withSourcesJar()
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }
