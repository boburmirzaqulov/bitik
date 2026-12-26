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

class RulesFixture(
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val fixture: RegularFile,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dbitik.rules.fixture=${fixture.asFile.path}")
}

dependencies {
    api(project(":core:i18n"))          // days and words are part of what the rules answer
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}

tasks.test {
    // what the page answers (written by tests/lib/rules-fixture.js): a new fixture must run the tests again
    jvmArgumentProviders.add(RulesFixture(rootProject.layout.projectDirectory.file("tests/fixtures/rules.tsv")))
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
    }
}
