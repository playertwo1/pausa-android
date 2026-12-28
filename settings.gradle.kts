// Estrutura multi-módulo conforme docs/SPEC.md §3.1. Módulos sem build próprio ainda são
// apenas diretórios vazios; cada Bxx adiciona o seu script ao criar o módulo.
pluginManagement {
    includeBuild("build-logic")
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

rootProject.name = "pausa-android"

include(":app")

// Domínio e métricas: Kotlin JVM puro, sem Android.
include(":core:domain")
include(":core:metrics")

// Infraestrutura Android.
include(":core:audio")
include(":core:asr")
include(":core:storage")
include(":core:design")

// Features (Compose).
include(":feature:onboarding")
include(":feature:session")
include(":feature:report")
include(":feature:history")
include(":feature:settings")
