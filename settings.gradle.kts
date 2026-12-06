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

rootProject.name = "Lifora"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":core:common")
include(":core:model")
include(":core:security")
include(":core:database")
include(":core:data")
include(":core:designsystem")
include(":core:ui")
include(":core:recordui")
include(":core:ai")
include(":core:sync")
include(":core:scan")
include(":feature:home")
include(":feature:inbox")
include(":feature:more")
include(":feature:settings")
include(":feature:lock")
include(":feature:finance")
include(":feature:secrets")
include(":feature:life")
include(":feature:pricebook")
include(":feature:search")
include(":feature:assistant")
include(":feature:prayer")
include(":feature:kit")
