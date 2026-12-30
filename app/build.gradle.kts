plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.novapixelstudios.resolve"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.novapixelstudios.resolve"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        manifestPlaceholders["label"] = "RESOLVE"
    }

    signingConfigs {
        // A public key, on purpose: every preview build from this repo can update the one before it.
        create("preview") {
            storeFile = file("preview.keystore")
            storePassword = "preview"
            keyAlias = "preview"
            keyPassword = "preview"
        }
        // The real key only exists as secrets on GitHub (see docs/release.md).
        System.getenv("RELEASE_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["label"] = "RESOLVE debug"
            signingConfig = signingConfigs.getByName("preview")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // The same as a release, but anyone can build and install it next to the real app.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            // On GitHub it carries the number of the run, so two previews can be told apart in Settings.
            versionNameSuffix = "-preview" + System.getenv("GITHUB_RUN_NUMBER")?.let { ".$it" }.orEmpty()
            signingConfig = signingConfigs.getByName("preview")
            matchingFallbacks += "release"
        }
    }

    buildFeatures { buildConfig = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Draws the way a phone does, with shaders and blur, when a test looks at the picture.
            all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
        }
    }
}

dependencies {
    implementation(project(":planner"))
    implementation(project(":data"))
    implementation(project(":design"))
    implementation(project(":alarm"))
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.serialization.json)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
