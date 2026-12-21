plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose.compiler)
}

android {
    compileSdk = 36
    namespace = "com.otaripper.android"
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.otaripper.android"
        minSdk = 29
        targetSdk = 36
        versionCode = 14
        versionName = "1.2.3-beta.5"

        ndk {
            abiFilters.add("arm64-v8a")
        }
    }

    val releaseKeystore = rootProject.file("keystore/ripp-n-flash.jks")
    signingConfigs {
        create("release") {
            if (releaseKeystore.exists()) {
                storeFile = releaseKeystore
                storePassword = System.getenv("RIPP_SIGNING_STORE_PASSWORD") ?: "rippnflash"
                keyAlias = System.getenv("RIPP_SIGNING_KEY_ALIAS") ?: "rippnflash"
                keyPassword = System.getenv("RIPP_SIGNING_KEY_PASSWORD") ?: "rippnflash"
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        jvmToolchain(21)
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation("junit:junit:4.13.2")
}

// ---------------------------------------------------------------------------
// Opt-in: refresh the bundled otaripper binary at build time.
//
// The repo commits the official otaripper release binary at
// app/src/main/jniLibs/arm64-v8a/libotaripper.so, so normal builds work
// offline and are reproducible. To fetch the latest (or a pinned) official
// release from GitHub as part of the build instead, pass:
//
//   ./gradlew assembleDebug -PfetchOtaripper=latest
//   ./gradlew assembleDebug -PfetchOtaripper=3.8.0
//
// Requires bash + curl + unzip + sha256sum on the build machine (same deps
// as ./fetch-otaripper.sh). Note: this rewrites a tracked file — commit the
// updated libotaripper.so afterwards if you want to keep it.
// ---------------------------------------------------------------------------
val fetchOtaripperArg = providers.gradleProperty("fetchOtaripper").orNull?.trim()

if (fetchOtaripperArg != null) {
    val fetchOtaripper by tasks.registering(Exec::class) {
        description = "Fetches the official otaripper Android ARM64 binary via fetch-otaripper.sh"
        group = "otaripper"
        val script = rootProject.file("fetch-otaripper.sh").absolutePath
        val useLatest = fetchOtaripperArg.isEmpty() || fetchOtaripperArg.equals("latest", ignoreCase = true)
        if (useLatest) {
            commandLine("bash", script)
        } else {
            commandLine("bash", script, fetchOtaripperArg)
        }
    }
    tasks.named("preBuild") { dependsOn(fetchOtaripper) }
}
