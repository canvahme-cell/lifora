plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.secrets"
}

dependencies {
    implementation(projects.core.security)
    implementation(projects.feature.lock)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.appcompat)
}
