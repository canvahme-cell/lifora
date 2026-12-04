plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.lock"
}

dependencies {
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.appcompat)
}
