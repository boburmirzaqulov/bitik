plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.design"
    // Compose 1.13 needs API 37.1 to compile against; what the app targets is decided in :app
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    // api: the tokens are Compose types (Color, Dp, TextStyle, RoundedCornerShape, Easing)
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.animation)
    implementation(libs.compose.ui.tooling.preview)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

// CssDriftTest reads the web side's CSS. Gradle has to know: otherwise it would take the test's old result from its cache
// after a change of the CSS, which is exactly when the test must run.
tasks.withType<Test>().configureEach {
    inputs.files(rootProject.files("web/index.html", "web/i18n-core.js", "editor-src.html"))
        .withPropertyName("webCss").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
