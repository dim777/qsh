// All plugin versions are declared once here (apply false); each module applies
// them WITHOUT a version. This is the canonical multi-module layout — applying a
// versioned plugin in a subproject while it's already on the root classpath
// triggers "plugin is already on the classpath with an unknown version".
plugins {
    kotlin("jvm") version "2.3.21" apply false
    kotlin("plugin.spring") version "2.3.21" apply false
    kotlin("kapt") version "2.3.21" apply false
    id("org.springframework.boot") version "4.1.0" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
    id("org.jooq.jooq-codegen-gradle") version "3.21.6" apply false
}

allprojects {
    group = "tech.ineb"
    version = "0.1.0"
    repositories { mavenCentral() }
}
