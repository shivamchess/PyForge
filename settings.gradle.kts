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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PyForge"

include(
    ":app",
    ":core:ui",
    ":core:editor",
    ":core:python",
    ":core:terminal",
    ":core:bridge",
    ":feature:workspace",
    ":feature:packages",
    ":feature:snippets",
)
