plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
}

kotlin {
    android {
        namespace = "dev.vikingsen.runereader.composeapp"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26

        androidResources {
            enable = true
        }

        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    jvm()

    sourceSets {
        commonMain.dependencies {
            api(project(":core:model"))
            api(project(":core:preferences"))
            api(project(":core:network"))
            api(project(":core:database"))
            api(project(":core:archive"))
            api(project(":core:epub"))
            api(project(":core:dictionary"))
            api(project(":domain"))
            api(project(":data"))
            api(project(":feature:login:api"))
            api(project(":feature:login:impl"))
            api(project(":feature:home:api"))
            api(project(":feature:home:impl"))
            api(project(":feature:library:api"))
            api(project(":feature:library:impl"))
            api(project(":feature:reader:api"))
            api(project(":feature:reader:impl"))
            api(project(":feature:settings:api"))
            api(project(":feature:settings:impl"))

            implementation(libs.jetbrains.compose.runtime)
            implementation(libs.jetbrains.compose.foundation)
            implementation(libs.jetbrains.compose.material3)
            implementation(libs.jetbrains.compose.material3.adaptive.navigation.suite)
            implementation(libs.jetbrains.compose.material.icons.extended)
            implementation(libs.jetbrains.compose.ui)
            implementation(libs.jetbrains.compose.components.resources)
            implementation(libs.jetbrains.compose.material3.adaptive)

            api(libs.androidx.navigation3.runtime)
            api(libs.jetbrains.navigation3.ui)
            api(libs.androidx.lifecycle.runtime.compose)
            api(libs.androidx.lifecycle.viewmodel.compose)
            api(libs.androidx.lifecycle.viewmodel.navigation3)

            api(libs.koin.core)
            api(libs.koin.compose)
            api(libs.koin.compose.viewmodel)
            api(libs.coil.compose)
            api(libs.okio)
            api(libs.kotlinx.serialization.json)
        }
        jvmTest.dependencies {
            implementation(libs.junit)
            implementation(libs.mockk)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "dev.vikingsen.runereader.composeapp.resources"
}
