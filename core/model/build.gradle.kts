plugins {
    alias(libs.plugins.kotlin.jvm)
}

configurations.configureEach {
    if (name.startsWith("kotlinCompilerPluginClasspath")) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-scripting-compiler-embeddable")
    }
}

dependencies {
    testImplementation(libs.junit)
}
