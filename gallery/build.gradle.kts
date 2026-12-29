// Not part of the product: a place where the design system's components are laid out and photographed.
// Compose previews in src/screenshotTest are rendered on the build machine (no device) and compared with
// pictures of the same components in the web app. It is an application module because the renderer needs
// the complete resource classes of every library, which only an application has.
plugins {
    alias(libs.plugins.android.application)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.gallery"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() } }
    defaultConfig {
        applicationId = "uz.bitik.gallery"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        screenshotTests.create("screenshotTest") {
            engineVersion = libs.versions.screenshot.get()
            targetVariants.add("debug")
            dependencies {
                implementation(libs.compose.ui.tooling)
                implementation(libs.screenshot.validation.api)
            }
        }
    }
}

// All previews are drawn in one process, which keeps much of what it drew: the pieces that LargeTextCheck lays out at once do not go into the
// usual 512 MB, and with 1536 it reached 1450. With the last pieces of the viewer, 1500 previews, 2 GB ended in an OutOfMemoryError; with 3 GB it
// comes to 2.8 and the process to 7.5 GB in all. Much further it cannot go on a machine of 16: then the parity previews and the checks need a
// process each (`--tests 'uz.bitik.gallery.parity.*'`).
tasks.withType<Test>().configureEach { maxHeapSize = "3g" }

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    implementation(project(":core:design"))
    implementation(project(":feature:home"))    // whole screens
    implementation(project(":feature:viewer"))  // the viewer's, without a document
    implementation(project(":core:i18n"))       // previews show the app's own words in every language
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
}
