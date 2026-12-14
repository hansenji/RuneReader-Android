plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "dev.vikingsen.runereader.core.opds"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26

        withHostTest {
            isIncludeAndroidResources = false
        }
    }

    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:model"))
            implementation(libs.ksoup)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest.dependencies {
            implementation(libs.junit)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
    }
}
