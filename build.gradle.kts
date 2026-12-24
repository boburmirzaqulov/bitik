// The Android Gradle plugin compiles Kotlin by itself ("built-in Kotlin"), so no Kotlin plugin is applied.
// Its default compiler is older than the one this project uses: the version is raised here.
// (No repositories here on purpose: the plugins block below makes Gradle use the ones in settings.gradle.kts.)
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
