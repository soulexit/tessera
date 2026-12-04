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
include(":apps:files")
include(":apps:calculator")
include(":apps:gallery")
include(":apps:camera")
include(":apps:music")
include(":apps:weather")
include(":apps:messaging")
include(":apps:people")
include(":apps:phone")
include(":apps:settings")
include(":tessera-core")
include(":tessera-controls")
include(":tessera-tiles")
include(":tessera-contacts")
include(":tessera-weather")
include(":tessera-testing")
include(":tessera-check")
