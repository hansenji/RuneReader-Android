pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "org.jetbrains.kotlin.jvm" ||
                requested.id.id == "org.jetbrains.kotlin.multiplatform"
            ) {
                useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:${requested.version}")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "RuneReader"

include(":app")
include(":baselineprofile")
include(":composeApp")
include(":desktopApp")
include(":core:model")
include(":core:preferences")
include(":core:network")
include(":core:database")
include(":core:archive")
include(":core:epub")
include(":core:dictionary")
include(":core:panels")
include(":core:opds")
include(":domain")
include(":data")
include(":feature:login:api")
include(":feature:login:impl")
include(":feature:home:api")
include(":feature:home:impl")
include(":feature:library:api")
include(":feature:library:impl")
include(":feature:reader:api")
include(":feature:reader:impl")
include(":feature:settings:api")
include(":feature:settings:impl")
