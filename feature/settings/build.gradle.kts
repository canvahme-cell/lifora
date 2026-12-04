plugins {
    alias(libs.plugins.lifora.android.feature)
}

android {
    namespace = "com.lifora.feature.settings"
}

dependencies {
    implementation(projects.feature.lock)
    implementation(libs.androidx.appcompat)
}
