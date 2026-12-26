plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.home"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() } }          // as :core:design, whose Compose asks for it
    defaultConfig { minSdk = libs.versions.minSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

class DiagFixture(
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val fixture: RegularFile,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dbitik.diag.fixture=${fixture.asFile.path}")
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    // api: the state holds the rules' types and pictures, the screen takes a Modifier
    api(project(":core:design"))
    api(project(":core:rules"))
    // for LibraryHomeStore alone. Only the app has a store, and brings it along: the gallery, which draws the screens, would otherwise need Room's build for the JVM
    compileOnly(project(":core:data"))
    testImplementation(project(":core:data"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
}

tasks.withType<Test>().configureEach {
    // what the page writes (tests/lib/diag-fixture.js): a new fixture must run the tests again
    jvmArgumentProviders.add(DiagFixture(rootProject.layout.projectDirectory.file("tests/fixtures/diag.tsv")))
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
