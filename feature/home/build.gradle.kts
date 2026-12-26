plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.home"
    compileSdk { version = release(37) { minorApiLevel = 1 } }          // as :core:design, whose Compose asks for it
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    // api: the state holds the rules' types and pictures, the screen takes a Modifier
    api(project(":core:design"))
    api(project(":core:rules"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

tasks.withType<Test>().configureEach {
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
