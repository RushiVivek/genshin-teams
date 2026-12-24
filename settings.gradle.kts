pluginManagement {
    repositories {
        google { content { includeGroupByRegex("androidx.*|com\\.android.*|com\\.google.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google { content { includeGroupByRegex("androidx.*|com\\.android.*|com\\.google.*") } }
        mavenCentral()
    }
}
rootProject.name = "genshin-teams"
include(":engine", ":app")
