plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "local.granboard.host"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "local.granboard.host"
        minSdk = 26
        // A sideloaded helper for old devices; newer targets need extra foreground-service setup.
        targetSdk = 27
        versionCode = 2
        versionName = "2.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi", "MissingApplicationIcon")
    }
}

abstract class CopySite : DefaultTask() {
    @get:InputDirectory
    abstract val webBuild: DirectoryProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(webBuild) { exclude("staticwebapp.config.json") }
            into(assets.get().dir("site"))
        }
    }
}

val copySite = tasks.register<CopySite>("copySite") {
    webBuild.set(rootProject.layout.projectDirectory.dir("../web/out"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copySite, CopySite::assets)
    }
}
