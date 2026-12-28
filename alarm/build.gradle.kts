plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.novapixelstudios.resolve.alarm"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 26 }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
    api(project(":planner"))
    api(project(":data"))
    implementation(project(":design"))
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
}
