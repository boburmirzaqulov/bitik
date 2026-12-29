plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.design"
    // Compose 1.13 needs API 37.1 to compile against; what the app targets is decided in :app
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() } }
    defaultConfig { minSdk = libs.versions.minSdk.get().toInt() }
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
    api("androidx.compose.animation:animation-core")    // the easing curves; its version comes from the BOM
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

// CssDriftTest and the tests of the icons read the web side: the page of today and the frozen one (WebPage.kt). Gradle has to know:
// otherwise it would take the tests' old result from its cache after a change of the CSS, which is exactly when the test must run.
tasks.withType<Test>().configureEach {
    inputs.files(rootProject.files("web/index.html", "web/editor-src.html", "tests/parity/reference/index.html"), rootProject.fileTree("web") { include("*.js") })
        .withPropertyName("webCss").withPathSensitivity(PathSensitivity.RELATIVE)
    // Android's text sizes, the same file that the browser tests read (tests/lib/font-scale-fixture.js)
    inputs.file(rootProject.file("tests/fixtures/font-scale.json")).withPropertyName("fontScale").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
