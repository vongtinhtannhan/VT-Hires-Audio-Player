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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "VT Hires Audio Player"
include(":app")
include(":core:common")
include(":core:model")
include(":core:database")
include(":feature:home")
include(":feature:player")
include(":feature:library")
include(":feature:settings")
include(":playback:media-service")
include(":playback:native-audio")
include(":source:local")
include(":source:navidrome")
include(":baselineprofile")
