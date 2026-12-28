plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.novapixelstudios.resolve.design"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 26 }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.foundation)
    api(libs.compose.animation)
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
}
