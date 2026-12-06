plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.life"
}

dependencies {
    implementation(projects.core.recordui)
    implementation(projects.core.scan)
    implementation(projects.feature.lock)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
}
