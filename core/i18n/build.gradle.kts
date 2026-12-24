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

// A translation is written in one place, web/i18n-dict.js. This small program (its own source set: it runs during
// the build and is not part of the library) reads that file strictly and writes it out as Kotlin.
val generator: SourceSet = sourceSets.create("generator")

val generateWords = tasks.register<JavaExec>("generateWords") {
    description = "Turns web/i18n-dict.js into Kotlin; fails on anything in it that it does not understand"
    val dictionary = rootProject.layout.projectDirectory.file("web/i18n-dict.js").asFile
    val out = layout.buildDirectory.dir("generated/words").get().asFile
    inputs.file(dictionary).withPathSensitivity(PathSensitivity.NONE)
    outputs.dir(out)
    classpath = generator.runtimeClasspath
    mainClass = "uz.bitik.i18n.generator.MainKt"
    args(dictionary.path, out.path)
    maxHeapSize = "128m"
    jvmArgs("-Dstderr.encoding=UTF-8")          // its messages quote Uzbek and Russian text, whatever the machine's locale
}
kotlin.sourceSets.named("main") { kotlin.srcDir(generateWords) }

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(generator.output)
}

tasks.test {
    // what the web side answers (written by tests/lib/i18n-fixture.js): a new fixture must run the tests again.
    // The tests read it relative to this folder, their working directory.
    inputs.file(rootProject.layout.projectDirectory.file("tests/fixtures/i18n.tsv")).withPathSensitivity(PathSensitivity.NONE)
    // the message (key, language, expected, actual) in the console and in CI's log, not only in the report
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
    }
}
