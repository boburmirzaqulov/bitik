plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(25)
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

class Fixture(
    @get:Input val name: String,
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val file: RegularFile,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dbitik.$name.fixture=${file.asFile.path}")
}

dependencies {
    api(project(":core:i18n"))          // days and words are part of what the rules answer
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

tasks.test {
    // rules: what the page answers (written by tests/lib/rules-fixture.js); viewer: what it and the native bars say to each other. A new fixture must run the tests again
    for (name in listOf("rules", "viewer")) jvmArgumentProviders.add(Fixture(name, rootProject.layout.projectDirectory.file("tests/fixtures/$name.tsv")))
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
    }
}
