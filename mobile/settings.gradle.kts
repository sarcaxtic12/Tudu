rootProject.name = "TuduMobile"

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

include(":tactile:tokens")
include(":tactile:physics")
include(":tactile:haptics")
include(":tactile:compose")
include(":shared")
include(":core:designsystem")
include(":composeApp")
include(":androidApp")
