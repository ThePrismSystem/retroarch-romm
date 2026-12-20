pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "retroarch-romm"
include(":app")
include(":romm-kit")
project(":romm-kit").projectDir = file("../../../deps/RomM-On-Demand/android/kit")
