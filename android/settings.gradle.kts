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
        mavenCentral()
    }
}

rootProject.name = "dartsync"
include(":app")
// The web app's on-device server; only available once `web` has been built.
if (file("../web/out/index.html").exists()) include(":webhost")
