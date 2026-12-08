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
        maven { url = uri("https://jitpack.io") }
        // YukiHookAPI Maven (HighCapable)
        maven { url = uri("https://raw.githubusercontent.com/HighCapable/maven-repository/main/repository/releases") }
    }
}

rootProject.name = "HyperCharge"
include(":app")