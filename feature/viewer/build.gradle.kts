plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "uz.bitik.viewer"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() } }          // as :core:design, whose Compose asks for it
    defaultConfig { minSdk = libs.versions.minSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

class Sources(
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) val folder: Directory,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dbitik.viewer.sources=${folder.asFile.path}")
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

dependencies {
    // api: the bars are drawn from the rules' state, and take a Modifier
    api(project(":core:design"))
    api(project(":core:rules"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

tasks.withType<Test>().configureEach {
    // ViewerWordsTest looks for every text that is asked for in them
    jvmArgumentProviders.add(Sources(layout.projectDirectory.dir("src/main/kotlin")))
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
