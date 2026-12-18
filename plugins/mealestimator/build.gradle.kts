// Meal estimator (personal build). An advisory panel in the Carbs dialog: it suggests carbs now and
// extended carbs from the AAPS food table, and the user copies them in and presses OK as usual.
// Removing ':plugins:mealestimator' from settings.gradle, or unticking the plugin, gives stock AAPS.
plugins {
    id("kmp-android-library")
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.metro)
}

// No registerKeyStrings: the few labels are English TextRef.Literal values, so this module needs no
// string owner entry in buildSrc and no change to the desktop or iOS shells.

kotlin {
    android {
        namespace = "app.aaps.plugins.mealestimator"
        withHostTest {
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":core:data"))
                implementation(project(":core:interfaces"))
                implementation(project(":core:keys"))
                implementation(project(":core:ui"))

                implementation(libs.jetbrains.compose.runtime)
                implementation(libs.jetbrains.compose.material.icons.extended)

                // Optional AI lookup (OpenRouter). JSON comes from core:interfaces (api).
                implementation(libs.io.ktor.client.core)
            }
        }

        androidMain {
            dependencies {
                implementation(libs.io.ktor.client.okhttp)
            }
        }

        getByName("androidHostTest") {
            dependencies {
                implementation(libs.org.junit.jupiter)
                implementation(libs.org.junit.jupiter.api)
                implementation(libs.com.google.truth)
                implementation(libs.io.ktor.client.mock)
                runtimeOnly(libs.org.junit.platform.launcher)
            }
        }
    }
}
