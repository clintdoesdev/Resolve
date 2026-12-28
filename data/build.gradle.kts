plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.novapixelstudios.resolve.data"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":planner"))
    api(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    implementation(libs.serialization.json)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(libs.coroutines.test)
}
