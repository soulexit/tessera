pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Tessera"

include(":apps:launcher")
include(":apps:calendar")
include(":apps:clock")
include(":apps:messaging")
include(":apps:people")
include(":apps:settings")
include(":tessera-core")
include(":tessera-controls")
include(":tessera-tiles")
include(":tessera-testing")
include(":tessera-check")
