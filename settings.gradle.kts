pluginManagement {
    repositories {
        google()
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
rootProject.name = "Khairiyat"
include(":core")
// Build only the plain-Kotlin core (no Android SDK needed): ./gradlew -PcoreOnly :core:test
if (providers.gradleProperty("coreOnly").isPresent) {
    rootProject.buildFileName = "build-core.gradle.kts"
} else {
    include(":app")
}
