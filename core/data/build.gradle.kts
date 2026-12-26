import org.gradle.process.CommandLineArgumentProvider

plugins {
    alias(libs.plugins.android.library)
    id("com.google.devtools.ksp")
}

android {
    namespace = "uz.bitik.data"
    compileSdk = 36
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The tests open the real database classes on the JVM, over a real SQLite (see testDatabase() in the tests).
    // The few Android calls Room makes on the way answer with a default there instead of throwing.
    testOptions { unitTests.isReturnDefaultValues = true }
    // the same odd texts for the JVM and for a phone
    sourceSets {
        getByName("test") { kotlin.directories.add("src/sharedTest/kotlin") }
        getByName("androidTest") { kotlin.directories.add("src/sharedTest/kotlin") }
    }
}

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }

// Room writes the schema of every database version here, and the files are committed: a migration can only be tested
// against the schema that really shipped. Not declared as an output: the debug and the release variant write the same
// file, and Gradle may empty a declared output before it restores it from its cache, the committed older versions
// included. If a cached build ever leaves a new file unwritten, MigrationTest says that it is missing.
val schemas = layout.projectDirectory.dir("schemas").asFile
class RoomSchemas(@get:Internal val dir: File) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("room.schemaLocation=${dir.path}")
}
ksp { arg(RoomSchemas(schemas)) }

tasks.withType<Test>().configureEach {
    mustRunAfter("kspDebugKotlin", "kspReleaseKotlin")          // never read a file that is just being written
    inputs.dir(schemas).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("bitik.schemas", schemas.path)
}

dependencies {
    api(libs.coroutines.android)              // Flow is part of this module's own interface
    api(project(":core:rules"))               // the files as the screens see them; what may be decided without a database
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.coroutines.test)
    testImplementation(project(":feature:home"))          // its model over the real store, which only this module can make
    // SQLite itself, for the JVM: the queries, transactions and migrations run for real in the unit tests
    testImplementation("androidx.sqlite:sqlite-bundled-jvm:2.6.2")
    // src/androidTest: the same database over the phone's own SQLite (:core:data:connectedDebugAndroidTest)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
