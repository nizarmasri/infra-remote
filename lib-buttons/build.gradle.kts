import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":core"))
    testImplementation(kotlin("test"))
    testImplementation(libs.junit)
    // Tests render every packed command with the production encoder (ir/IMPORT_MAPPING.md, section 0).
    testImplementation(project(":ir"))
}

tasks.test {
    useJUnit()
    maxHeapSize = "1g"
    // The tests read the real pack; rerun them whenever it changes.
    inputs.file(rootProject.file("app/src/main/assets/irdb/buttons.pack")).withPathSensitivity(PathSensitivity.NONE)
    inputs.file(rootProject.file("ir/SUPPORTED_PROTOCOLS.txt")).withPathSensitivity(PathSensitivity.NONE).optional()
}
