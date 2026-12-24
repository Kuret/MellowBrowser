pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Public CI runners share Maven Central's IP quota. Limit this mirror to the test runtime.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content { includeGroup("org.robolectric") }
        }
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven("https://maven.mozilla.org/maven2/")
            }
            filter { includeGroupByRegex("org\\.mozilla(\\..*)?") }
        }
    }
}
rootProject.name = "MellowBrowser"
include(":core", ":app", ":smoke")
if (providers.gradleProperty("upgradeApks").isPresent) include(":upgrade")
