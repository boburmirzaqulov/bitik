import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import java.util.Properties
import javax.inject.Inject
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.process.ExecOperations
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes

plugins {
    alias(libs.plugins.android.application)
}

// The version is written once, in version.properties: build.sh stamps it into the web app too.
val appVersion = Properties().apply { rootProject.file("version.properties").inputStream().use(::load) }

// The upload key never enters the repository (keys/ is ignored). Without the key and its password file
// the release is left unsigned.
val uploadKey = rootProject.file("keys/bitik-upload.jks")
val uploadPassword = rootProject.file("keys/parol.txt")

android {
    namespace = "uz.bitik.muharrir"
    compileSdk { version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = libs.versions.compileSdkMinor.get().toInt() } }          // as :core:design, whose Compose asks for it; targetSdk below decides how the app behaves
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "uz.bitik.muharrir"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersion.getProperty("VERSION_CODE").toInt()
        versionName = appVersion.getProperty("VERSION_NAME")
    }

    // The Java files lie beside the Kotlin ones, as in one source root, until they are Kotlin too: this line goes with the last of them.
    sourceSets { getByName("main") { java.directories.add("src/main/kotlin") } }

    signingConfigs {
        if (uploadKey.isFile && uploadPassword.isFile) {
            create("upload") {
                val password = uploadPassword.readLines().first()   // the first line, as keytool and bundletool read it
                storeFile = uploadKey
                storePassword = password
                keyAlias = "upload"
                keyPassword = password
            }
        }
    }

    buildTypes {
        release {
            // R8 removes unused code and optimises, but only in the packages named here: the libraries and the drawing code. Compose is
            // written for that (without it the package is 1 MB larger). The rest (muharrir, data, rules) stays as it was written, so
            // that a stack trace in the journal has true line numbers without a mapping file: tests/check_package.py compares them.
            optimization {
                enable = true
                packageScope = setOf(
                    "android.support.**", "androidx.**", "kotlin.**", "kotlinx.**", "_COROUTINE.**", "org.**",
                    "uz.bitik.design.**", "uz.bitik.home.**", "uz.bitik.viewer.**", "uz.bitik.i18n.**",
                )
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload")
            // the package is the same whatever commit or folder it was built from
            vcsInfo.include = false
        }
    }

    // The language level of the code. Android's own tools document Java 17 as the newest they support, so
    // this stays 17 although the compiler below is JDK 25. Kotlin follows it (jvmTarget = targetCompatibility).
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // read straight from the package by the WebView: fonts, the archive reader, PDF character maps
        noCompress += listOf("woff2", "wasm", "bcmap")
        // Of Bitik's languages, those that AndroidX has its few texts for screen readers in ("Close", "Dropdown menu"...): 80 others were
        // 60 KB. Bitik's own texts are not among the resources.
        localeFilters += listOf("en", "ru", "uz")
    }

    packaging {
        // Compose's helper for walking along a path before Android 14: nothing here does, and check_package.py finds it when something will.
        // Without it the app has no native code at all.
        jniLibs { excludes += "**/libandroidx.graphics.path.so" }
        resources {
            // Kotlin's reflection tables and build leftovers: nothing in the app reads them
            excludes += setOf("kotlin/**", "META-INF/*.version", "META-INF/*.kotlin_module", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
            // one more copy of the Apache License for each AndroidX library: its text is on the app's own licences page
            excludes += "META-INF/androidx/**/LICENSE.txt"
        }
    }

    dependenciesInfo {
        // no signed list of dependencies inside the app: the build file in this repository is that list
        includeInApk = false
        includeInBundle = false
    }
}

// The project is built with JDK 25: javac and the Kotlin compiler run on it whatever JDK started Gradle
// (Gradle itself is put on 25 by gradle/gradle-daemon-jvm.properties). A missing JDK 25 is an error, not a
// download: no toolchain repository is configured on purpose.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    // the native store that shadows the page's localStorage (Room and coroutines come with it)
    implementation(project(":core:data"))
    implementation(project(":core:i18n"))          // which language, for the pages and for this side
    implementation(project(":feature:home"))       // the native screens, and Compose with them
    implementation(project(":feature:viewer"))     // the native bars and windows over a document
    implementation(libs.activity)                  // ComponentActivity: what a ComposeView needs around it

    // TextSizesTest: the part of the text sizes that needs no phone
    testImplementation(libs.junit)
}

// Android's text sizes, the same file that the browser tests read (tests/lib/font-scale-fixture.js)
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("tests/fixtures/font-scale.json")).withPropertyName("fontScale").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.file("web/index.html")).withPropertyName("webHome").withPathSensitivity(PathSensitivity.RELATIVE)          // PrivacyPolicyTest
    inputs.dir(rootProject.file("feature/viewer/src/main/kotlin")).withPropertyName("viewerSources").withPathSensitivity(PathSensitivity.RELATIVE)          // TextSizesTest
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// The web app (viewer, editor, their libraries and the Content-Security-Policy) is put together by
// "build.sh --assets" in <root>/assets, where the browser tests read it. This task runs that script and
// hands a copy to the Android build, so Gradle knows when the app's assets are stale.
abstract class WebBuildLock : BuildService<BuildServiceParameters.None>

abstract class WebAssets @Inject constructor(
    private val exec: ExecOperations,
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val root: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    // "bash" is taken from PATH; on Windows that can be WSL's instead of Git Bash: -Pbitik.bash=<path> picks one
    @get:Input
    abstract val bash: Property<String>

    @TaskAction
    fun build() {
        val dir = root.get().asFile
        check(dir.resolve("libs").isDirectory) { "The viewer libraries are missing: run ./setup-libs.sh first" }
        exec.exec {
            workingDir = dir
            // always <root>/libs, the folder this task watches, whatever LIBS says in the caller's environment
            environment("LIBS", dir.resolve("libs").absolutePath)
            commandLine(bash.get(), "build.sh", "--assets")
        }
        files.sync {
            from(dir.resolve("assets"))
            into(outputDir)
        }
    }
}

// every variant writes through the same <root>/assets, so two of them must not run at once
val webBuildLock = gradle.sharedServices.registerIfAbsent("webBuildLock", WebBuildLock::class) {
    maxParallelUsages = 1
}

// What Kotlin's compiler writes about our own classes for other compilers and for reflection: nothing reads it in the app, and R8 keeps it where it
// does not optimise. 20 KB of a package that has little room left (docs/native-migration.md).
abstract class NoKotlinMetadata : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor = object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) =
            if (descriptor == "Lkotlin/Metadata;" || descriptor == "Lkotlin/coroutines/jvm/internal/DebugMetadata;") null else super.visitAnnotation(descriptor, visible)
    }
    override fun isInstrumentable(classData: ClassData) = classData.className.startsWith("uz.bitik.")
}

androidComponents {
    onVariants(selector().withBuildType("release")) { it.instrumentation.transformClassesWith(NoKotlinMetadata::class.java, InstrumentationScope.ALL) {} }
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val webAssets = tasks.register<WebAssets>("webAssets$name") {
            group = "build"
            description = "Builds the web app (build.sh --assets) for the ${variant.name} variant"
            val top = rootProject.layout.projectDirectory
            root = top
            sources.from(
                top.dir("web"), top.dir("libs"),
                top.file("build.sh"), top.file("version.properties"),
            )
            bash = providers.gradleProperty("bitik.bash").orElse("bash")
            usesService(webBuildLock)
            // <root>/assets is this task's second product (the browser tests read it), but it is not declared
            // as an output because the task of every variant writes it: at least notice when it is gone
            outputs.upToDateWhen { top.file("assets/index.html").asFile.isFile }
        }
        variant.sources.assets?.addGeneratedSourceDirectory(webAssets, WebAssets::outputDir)
    }
}
