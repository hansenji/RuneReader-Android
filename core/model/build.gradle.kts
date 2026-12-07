plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()

    sourceSets {
        jvmTest.dependencies {
            implementation(libs.junit)
        }
    }
}

configurations.configureEach {
    if (name.startsWith("kotlinCompilerPluginClasspath")) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-scripting-compiler-embeddable")
    }
}
