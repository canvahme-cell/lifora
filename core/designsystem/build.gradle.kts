plugins {
    alias(libs.plugins.lifora.android.library)
    alias(libs.plugins.lifora.android.compose)
}

android {
    namespace = "com.lifora.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
}
