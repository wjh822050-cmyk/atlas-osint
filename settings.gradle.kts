pluginManagement {
    repositories {
        // Resolve Kotlin Gradle plugins from the Plugin Portal first.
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
rootProject.name = "AtlasOsint"
include(":app")
