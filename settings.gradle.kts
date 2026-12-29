pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Maven Central limits how often one address may ask, and CI runners share theirs ("429 Too Many
        // Requests" stopped a build): Google's mirror of Maven Central is asked first. Whichever answers,
        // every file must match its sha256 in gradle/verification-metadata.xml.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // every module takes its libraries from here, so one place decides where code may come from
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }   // see above
        mavenCentral()
    }
}

rootProject.name = "bitik"
include(":app")
include(":core:i18n")     // the app's words in Kotlin: the same dictionary and alphabets as the web side
include(":core:rules")    // lists, search, days, limits, names, merging: what the home screen decides, without Android
include(":core:design")   // colours, type, sizes and components in Compose
include(":feature:home")   // the home page and Settings: what they show, what they say back, and the model behind them
include(":feature:viewer")   // the bars and windows over an open document; what they show and do is decided in :core:rules
include(":gallery")         // not shipped: components laid out for screenshots
include(":core:data")     // favourites, recent files, reading positions and settings in a native store
