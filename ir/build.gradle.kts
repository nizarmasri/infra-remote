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

// Build-time tools (the raw-capture recognizer). Not part of the module's jar, so the app never
// ships them. They see the main source set's internals.
val tools: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += output + compileClasspath + sourceSets.main.get().runtimeClasspath
}
kotlin.target.compilations.getByName("tools").associateWith(kotlin.target.compilations.getByName("main"))
kotlin.target.compilations.getByName("test").associateWith(kotlin.target.compilations.getByName("tools"))

dependencies {
    api(project(":core"))
    testImplementation(tools.output)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
    maxHeapSize = "1g"
}

// ./gw :ir:recognize -Pin=/abs/in.jsonl -Pout=/abs/out.jsonl   (see ir/IMPORT_MAPPING.md section 5)
tasks.register<JavaExec>("recognize") {
    group = "infra"
    description = "Recognises the protocol and parameters of raw IR captures (JSON Lines in, JSON Lines out)."
    classpath = tools.runtimeClasspath
    mainClass.set("app.infra.ir.tools.RecognizeMainKt")
    maxHeapSize = "2g"
    val inPath = providers.gradleProperty("in")
    val outPath = providers.gradleProperty("out")
    argumentProviders.add(CommandLineArgumentProvider { listOf(inPath.get(), outPath.get()) })
}
