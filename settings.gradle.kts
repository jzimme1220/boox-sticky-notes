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
        // Optional: Uncomment to enable native Onyx BOOX Pen SDK raw-drawing EPD mode.
        // maven { url = uri("https://repo.boox.com/repository/maven-public/") }
    }
}

rootProject.name = "BooxStickyNotes"
include(":app")
