buildscript {
    dependencies {
        // Pins the Kotlin version used by the Android Gradle plugin's built-in Kotlin support.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
