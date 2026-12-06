plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.lifora.core.scan"
}

dependencies {
    implementation(projects.core.data)
    implementation(projects.core.ai)
    implementation(libs.mlkit.text)
    implementation(libs.mlkit.translate)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
