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

rootProject.name = "LogiBot"

include(":app")        // UI (Compose), Navigation, ViewModels
include(":engine")     // Kotlin puro: simulação, interpretador, modelo de fase
include(":data")       // Room (progresso) + DataStore (configurações)
include(":levelcheck") // JVM: solver/verificador de fases (só build/CI, fora do APK)
