/*
 * Hush - a modern companion for the MT6789 Core Governor.
 *
 * The hibernate engine is derived from Brevent's ideas and protocol heritage.
 * Code: WTFPL / MIT. See LICENSE and NOTICE.
 */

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

rootProject.name = "Hush"
include(":app")
