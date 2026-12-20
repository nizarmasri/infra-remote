pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Infra"

// :core        contracts and shared model (pure Kotlin/JVM)
// :ir          protocol encoders and the press/hold send engine (pure Kotlin/JVM)
// :lib-buttons reader for the bundled TV / button-device code library (pure Kotlin/JVM)
// :lib-ac      reader for the bundled air-conditioner library (pure Kotlin/JVM)
// :app         the Android app (Compose)
include(":core", ":ir", ":lib-buttons", ":lib-ac", ":app")

// Development-only IR capability probe (never shipped).
include(":irprobe")
project(":irprobe").projectDir = file("tools/irprobe")
