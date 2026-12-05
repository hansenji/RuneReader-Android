plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
}

android {
    namespace = "dev.vikingsen.runereader.core.preferences"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            val roboSdkDir = file("${System.getProperty("user.home")}/.m2/repository/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7")
            if (roboSdkDir.isDirectory) {
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", roboSdkDir.absolutePath)
            }
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.datastore.core)
    implementation(libs.androidx.datastore.core.okio)
    implementation(libs.androidx.datastore.tink)
    implementation(libs.google.tink.android)
    implementation(libs.okio)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.koin.core)
    implementation(libs.koin.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
